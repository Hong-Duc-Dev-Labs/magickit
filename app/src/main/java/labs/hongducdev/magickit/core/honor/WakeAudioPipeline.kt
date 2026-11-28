package labs.hongducdev.magickit.core.honor

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Blocks wake-word decoding while media audio is playing (plus a 1s tail) so videos/music
 * speaking "Ok Google" don't self-trigger the assistant.
 */
internal class PlaybackGate(context: Context) {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private var lastMediaAt = -1_000L

    @Synchronized
    fun blocks(): Boolean {
        val active = audio.isMusicActive || audio.activePlaybackConfigurations.isNotEmpty()
        val now = SystemClock.elapsedRealtime()
        if (active) lastMediaAt = now
        return now - lastMediaAt < 1_000L
    }
}

/**
 * Lightweight adaptive-floor Voice Activity Detector (VAD) with a 0.8s pre-roll ring buffer.
 * Keeps Vosk idle during silence to save CPU and battery, while preserving the start of "Ok".
 */
internal class SpeechGate {
    var ended: Boolean = false
        private set

    private val history = ShortArray(12_800) // 0.8s @ 16kHz
    private val noise = DoubleArray(40)
    private var noiseCount = 0
    private var noisePos = 0
    private var pos = 0
    private var filled = 0
    private var tail = 0
    private var total = 0L
    private var fed = 0L

    fun prepare(audio: ShortArray, length: Int): ShortArray? {
        var energy = 0.0
        for (i in 0 until length) {
            val s = audio[i].toDouble()
            energy += s * s
        }
        val db = log10(max(1.0, sqrt(energy / length)) / 32768.0) * 20.0
        noise[noisePos] = db
        noisePos = (noisePos + 1) % noise.size
        noiseCount = min(noise.size, noiseCount + 1)

        var floor = -65.0
        if (noiseCount >= 10) {
            floor = noise[0]
            for (i in 1 until noiseCount) {
                floor = min(floor, noise[i])
            }
        }
        val threshold = max(-60.0, min(-48.0, floor + 3.0))
        val voice = db >= threshold
        val wasActive = tail > 0
        tail = if (voice) 16_000 else max(0, tail - length)
        ended = wasActive && tail == 0

        val active = wasActive || voice
        var output: ShortArray? = if (active) audio else null
        if (active && !wasActive) {
            val count = min(filled.toLong(), total - fed).toInt()
            output = ShortArray(count + length)
            val start = ((pos - count) + history.size) % history.size
            for (i in 0 until count) {
                output[i] = history[(start + i) % history.size]
            }
            System.arraycopy(audio, 0, output, count, length)
        }

        for (i in 0 until length) {
            history[pos] = audio[i]
            pos = (pos + 1) % history.size
        }
        filled = min(history.size, filled + length)
        total += length
        if (active) fed = total
        return output
    }
}

/**
 * Tracks recent audio loudness (dBFS) over the last 1 second so faint background chatter
 * below the sensitivity threshold cannot trigger a wake event.
 */
internal class WakeLevel {
    private val levels = DoubleArray(16)
    private val times = LongArray(16)
    private var count = 0
    private var next = 0

    @Synchronized
    fun add(audio: ShortArray, length: Int, nowMs: Long) {
        if (length <= 0) return
        var energy = 0.0
        for (i in 0 until length) {
            val s = audio[i].toDouble()
            energy += s * s
        }
        levels[next] = log10(max(1.0, sqrt(energy / length)) / 32768.0) * 20.0
        times[next] = nowMs
        next = (next + 1) % levels.size
        count = min(count + 1, levels.size)
    }

    @Synchronized
    fun allows(sensitivity: Int, nowMs: Long): Boolean {
        val threshold = -25.0 - (sensitivity * 0.4)
        for (i in 0 until count) {
            val age = nowMs - times[i]
            if (age in 0..1_000L && levels[i] >= threshold) {
                return true
            }
        }
        return false
    }
}

/**
 * Constrained Vosk grammar with wake phrases + rich confuser/filler words (plus "[unk]")
 * so normal conversation maps to fillers or [unk] instead of false-matching "okay google".
 */
internal object WakeGrammar {
    private val words = listOf(
        "okay google",
        "hey google",
        "ok google",
        "[unk]",
        // Acoustic confusers for "ok/okay/hey" and "google"
        "okay", "hey", "hi", "oh", "ah", "uh", "um", "yes", "no", "yeah", "hello", "alright",
        "sorry", "thank you", "thanks", "please", "good", "go", "going", "cool", "call", "open",
        "close", "look", "book", "cook", "local", "total", "people", "little", "middle", "table",
        "double", "trouble", "couple", "bubble", "normal", "purple", "circle", "single", "simple",
        "apple", "final", "one", "two", "three", "the", "and", "you", "what", "where", "when",
        "why", "how", "who", "right", "left", "well", "come on", "home", "baby", "money", "mama",
        "number", "boom", "this", "that", "there", "here", "wait", "stop", "start", "play", "back",
        "time", "today", "now", "later",
    )

    fun buildJson(): String = JSONArray(words).toString()
}

/**
 * Strict wake-word verifier for Vosk JSON outputs to eliminate false triggers.
 */
internal object VoskWakeVerifier {
    private val exactPhrases = setOf(
        "okay google",
        "hey google",
        "ok google",
    )

    fun isExactWakePhrase(raw: String): Boolean {
        if (raw.isBlank()) return false
        return OkGoogleWakeWordMatcher.normalize(raw) in exactPhrases
    }

    fun isConfidentFinalWords(
        text: String,
        wordConfidences: List<Double>,
        minWordConfidence: Double = 0.75,
    ): Boolean {
        if (!isExactWakePhrase(text)) return false
        if (wordConfidences.isEmpty()) return true
        return wordConfidences.size >= 2 && wordConfidences.all { it >= minWordConfidence }
    }

    /**
     * For Vosk final results (when setWords(true) is enabled), requires both an exact wake phrase
     * and every recognized word to meet minWordConfidence.
     */
    fun isConfidentFinal(json: String, minWordConfidence: Double = 0.75): Boolean {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return false
        val text = obj.optString("text", "").trim()
        val words = obj.optJSONArray("result")
        val confidences = if (words == null) {
            emptyList()
        } else {
            List(words.length()) { i -> words.optJSONObject(i)?.optDouble("conf", 0.0) ?: 0.0 }
        }
        return isConfidentFinalWords(text, confidences, minWordConfidence)
    }
}
