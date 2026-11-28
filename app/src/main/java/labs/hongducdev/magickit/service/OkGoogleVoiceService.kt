package labs.hongducdev.magickit.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import labs.hongducdev.magickit.MainActivity
import labs.hongducdev.magickit.core.honor.CircleToSearchTrigger
import labs.hongducdev.magickit.core.honor.PlaybackGate
import labs.hongducdev.magickit.core.honor.SpeechGate
import labs.hongducdev.magickit.core.honor.VoskWakeVerifier
import labs.hongducdev.magickit.core.honor.WakeGrammar
import labs.hongducdev.magickit.core.honor.WakeLevel
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import java.io.IOException

/**
 * Offline hands-free "Ok Google / Hey Google" wake-word listener using Vosk + adaptive VAD
 * (modeled after Trợ lý VXM):
 * - Zero beep sounds, works offline and with screen off (wakes screen via WakeLock + AssistTriggerActivity).
 * - PlaybackGate skips decoding during media playback so videos don't self-trigger.
 * - SpeechGate keeps Vosk idle during silence to save battery.
 * - Releases AudioRecord completely before invoking AssistTriggerActivity.showAssist(), then
 *   monitors AudioManager.activeRecordingConfigurations to resume right after Google finishes.
 */
class OkGoogleVoiceService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var playbackGate: PlaybackGate
    private lateinit var audioManager: AudioManager

    @Volatile
    private var destroyed = false
    @Volatile
    private var audioRunning = false
    private var loadingModel = false
    private var assistantOpen = false
    private var assistantStarted = false
    private var assistantMicSeen = false
    private var assistantStartedAt = 0L
    private var launchDeadline = 0L
    private var micIdleSince = 0L
    private var sessionId = 0L
    private var audioClosing = false
    private var restartAfterClose = false

    private var recognizer: Recognizer? = null
    private var recorder: AudioRecord? = null
    private var workerThread: Thread? = null
    private val wakeLevel = WakeLevel()

    private var candidateSamples = -1L
    private var totalSamples = 0L

    private val resumeRunnable = Runnable {
        if (!destroyed && !assistantOpen) {
            startListening()
        }
    }

    private val healthCheck = object : Runnable {
        override fun run() {
            if (destroyed) return
            val now = SystemClock.elapsedRealtime()
            if (assistantOpen) {
                if (!assistantStarted && now >= launchDeadline) {
                    AssistTriggerActivity.closeSession(sessionId)
                    finishAssistant(sessionId)
                    return
                }
                if (assistantStarted && !AssistTriggerActivity.hasSession(sessionId)) {
                    finishAssistant(sessionId)
                    return
                }
                if (assistantStarted) {
                    val micBusy = audioManager.activeRecordingConfigurations.isNotEmpty() || playbackGate.blocks()
                    if (micBusy) {
                        assistantMicSeen = true
                        micIdleSince = 0L
                    } else {
                        if (micIdleSince == 0L) micIdleSince = now
                        val idleEnough = now - micIdleSince >= 1_000L
                        val waitedEnough = assistantMicSeen || (now - assistantStartedAt >= 5_000L)
                        if (idleEnough && waitedEnough) {
                            finishAssistant(sessionId)
                            return
                        }
                    }
                }
                mainHandler.postDelayed(this, 500L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        playbackGate = PlaybackGate(this)
        audioManager = getSystemService(AudioManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ASSISTANT_STARTED -> {
                val sid = intent.getLongExtra(AssistTriggerActivity.EXTRA_SESSION_ID, 0L)
                if (assistantOpen && sid == sessionId) {
                    assistantStarted = true
                    assistantStartedAt = SystemClock.elapsedRealtime()
                }
                return START_STICKY
            }
            ACTION_ASSISTANT_CLOSED -> {
                val sid = intent.getLongExtra(AssistTriggerActivity.EXTRA_SESSION_ID, 0L)
                if (assistantOpen) {
                    finishAssistant(sid)
                }
                return START_STICKY
            }
        }

        if (!hasAudioPermission(this)) {
            _statusText.value = "Chưa có quyền Micro"
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        runCatching {
            startForegroundCompat(buildNotification())
        }.onFailure { err ->
            Log.e(TAG, "startForeground failed", err)
            _statusText.value = "Không bật được dịch vụ micro nền"
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true
        if (cachedModel == null) {
            loadModel()
        } else {
            startListening()
        }
        return START_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun loadModel() {
        if (destroyed || loadingModel) return
        loadingModel = true
        _statusText.value = "Đang nạp bộ nhận giọng nói offline..."
        StorageService.unpack(
            this,
            "model-en",
            "model-en",
            { model ->
                loadingModel = false
                if (destroyed) {
                    model.close()
                } else {
                    cachedModel = model
                    startListening()
                }
            },
            { error: IOException ->
                loadingModel = false
                Log.e(TAG, "Failed to unpack Vosk model", error)
                _statusText.value = "Lỗi nạp model giọng nói: ${error.message}"
                mainHandler.postDelayed({ loadModel() }, 5_000L)
            },
        )
    }

    @SuppressLint("MissingPermission")
    private fun startListening() {
        if (destroyed || assistantOpen) return
        if (audioClosing) {
            restartAfterClose = true
            return
        }
        if (audioRunning) return
        val model = cachedModel ?: run {
            loadModel()
            return
        }

        val rec = runCatching {
            Recognizer(model, SAMPLE_RATE, WakeGrammar.buildJson()).apply {
                setWords(true)
            }
        }.getOrElse { err ->
            Log.e(TAG, "Recognizer init failed", err)
            _statusText.value = "Lỗi khởi tạo bộ nhận giọng nói"
            return
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE.toInt(),
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val audioRec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE.toInt(),
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, 8_192),
        )
        if (audioRec.state != AudioRecord.STATE_INITIALIZED) {
            audioRec.release()
            rec.close()
            _statusText.value = "Micro đang bận, đang thử lại..."
            mainHandler.postDelayed(resumeRunnable, 2_000L)
            return
        }

        recognizer = rec
        recorder = audioRec
        candidateSamples = -1L
        totalSamples = 0L
        audioRunning = true
        _statusText.value = "Đang nghe \"Ok Google / Hey Google\" (offline)"

        val thread = Thread({ runAudioLoop(audioRec, rec) }, "magickit-wake-audio")
        workerThread = thread
        thread.start()
    }

    private fun runAudioLoop(audioRec: AudioRecord, rec: Recognizer) {
        val buffer = ShortArray(1_280) // 80ms @ 16kHz
        var gate = SpeechGate()
        var wasBlocked = false
        try {
            audioRec.startRecording()
            while (audioRunning && !destroyed) {
                val read = audioRec.read(buffer, 0, buffer.size)
                if (!audioRunning || destroyed) break
                if (read <= 0) continue

                if (playbackGate.blocks()) {
                    if (!wasBlocked) {
                        rec.reset()
                        gate = SpeechGate()
                        candidateSamples = -1L
                        wasBlocked = true
                    }
                    continue
                }
                if (wasBlocked) {
                    rec.reset()
                    gate = SpeechGate()
                    candidateSamples = -1L
                    wasBlocked = false
                }

                val now = SystemClock.elapsedRealtime()
                wakeLevel.add(buffer, read, now)
                totalSamples += read

                val input = gate.prepare(buffer, read) ?: continue
                val count = if (input === buffer) read else input.size
                val isFinal = rec.acceptWaveForm(input, count)
                val json = if (isFinal) rec.result else rec.partialResult
                if (gate.ended) {
                    rec.reset()
                }

                if (checkWakeCandidate(json, partial = !isFinal, nowMs = now)) {
                    mainHandler.post { onWakeDetected() }
                    break
                }
            }
        } catch (err: Exception) {
            if (audioRunning && !destroyed) {
                Log.w(TAG, "Audio loop error: ${err.message}")
                mainHandler.post {
                    stopAudioAsync {
                        mainHandler.postDelayed(resumeRunnable, 1_500L)
                    }
                }
            }
        } finally {
            runCatching { audioRec.stop() }
        }
    }

    private fun checkWakeCandidate(json: String, partial: Boolean, nowMs: Long): Boolean {
        val loudEnough = wakeLevel.allows(DEFAULT_SENSITIVITY, nowMs)
        if (!loudEnough) {
            candidateSamples = -1L
            return false
        }

        if (!partial) {
            candidateSamples = -1L
            return VoskWakeVerifier.isConfidentFinal(json, MIN_WORD_CONFIDENCE)
        }

        val text = runCatching {
            JSONObject(json).optString("partial", "").trim()
        }.getOrDefault("")
        if (!VoskWakeVerifier.isExactWakePhrase(text)) {
            candidateSamples = -1L
            return false
        }
        if (candidateSamples < 0L) {
            candidateSamples = totalSamples
        }
        // Require >= 240ms (3840 samples @ 16kHz) of stable exact partial match to avoid false triggers
        return (totalSamples - candidateSamples) >= STABLE_PARTIAL_SAMPLES
    }

    private fun onWakeDetected() {
        if (destroyed || assistantOpen) return
        assistantOpen = true
        assistantStarted = false
        assistantMicSeen = false
        micIdleSince = 0L
        _statusText.value = "Đã gọi Ok Google, tạm nghỉ nghe..."

        // Release AudioRecord & Recognizer completely before opening Google Assistant
        stopAudioAsync {
            if (!destroyed) {
                launchAssistantAfterMicReleased()
            }
        }
    }

    private fun launchAssistantAfterMicReleased() {
        val prevSession = sessionId
        val replacing = prevSession != 0L && AssistTriggerActivity.hasSession(prevSession)
        if (replacing) {
            AssistTriggerActivity.closeSession(prevSession)
        }

        sessionId = SystemClock.elapsedRealtimeNanos()
        launchDeadline = SystemClock.elapsedRealtime() + 10_000L

        // Wake the screen briefly if locked/off (same as VXM)
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "magickit:okgoogle",
            )
            wl.acquire(5_000L)
        }

        CircleToSearchTrigger.warmUpGoogleApp(this)
        mainHandler.postDelayed(healthCheck, 1_500L)

        val launch = Runnable {
            if (!AssistTriggerActivity.launch(this, sessionId)) {
                finishAssistant(sessionId)
            }
        }
        if (replacing) {
            mainHandler.postDelayed(launch, 350L)
        } else {
            launch.run()
        }
    }

    private fun finishAssistant(id: Long) {
        if (!assistantOpen || (id != 0L && id != sessionId)) return
        assistantOpen = false
        assistantStarted = false
        mainHandler.removeCallbacks(healthCheck)
        mainHandler.removeCallbacks(resumeRunnable)
        _statusText.value = "Đang chuẩn bị lắng nghe lại..."
        mainHandler.postDelayed(resumeRunnable, RESUME_COOLDOWN_MS)
    }

    private fun stopAudioAsync(onStopped: (() -> Unit)? = null) {
        audioRunning = false
        val oldRecorder = recorder
        val oldRecognizer = recognizer
        val oldThread = workerThread
        recorder = null
        recognizer = null
        workerThread = null

        if (oldRecorder == null && oldRecognizer == null && oldThread == null) {
            onStopped?.invoke()
            return
        }

        audioClosing = true
        Thread({
            runCatching { oldRecorder?.stop() }
            if (oldThread != null && oldThread !== Thread.currentThread()) {
                runCatching { oldThread.join(1_500L) }
            }
            runCatching { oldRecorder?.release() }
            runCatching { oldRecognizer?.close() }
            mainHandler.post {
                audioClosing = false
                onStopped?.invoke()
                if (restartAfterClose && !destroyed && !assistantOpen) {
                    restartAfterClose = false
                    startListening()
                }
            }
        }, "magickit-wake-close").start()
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID_V2)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Lắng nghe Ok Google",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Lắng nghe khẩu lệnh Ok Google / Hey Google offline (Vosk)"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            mgr.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            20,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopAction = PendingIntent.getService(
            this,
            21,
            Intent(this, OkGoogleVoiceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setContentTitle("MagicKit · Đang nghe \"Ok Google\"")
            .setContentText("Nói \"Ok Google\" hoặc \"Hey Google\" (offline, không tiếng bíp)")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openApp)
            .addAction(0, "Tạm tắt", stopAction)
            .build()
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        stopAudioAsync()
        _isRunning.value = false
        _statusText.value = ""
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MagicKitOkGoogle"
        private const val CHANNEL_ID = "magickit_ok_google_v3"
        private const val LEGACY_CHANNEL_ID = "magickit_ok_google"
        private const val LEGACY_CHANNEL_ID_V2 = "magickit_ok_google_v2"
        private const val NOTIFICATION_ID = 4106
        private const val SAMPLE_RATE = 16_000f
        private const val DEFAULT_SENSITIVITY = 45
        private const val MIN_WORD_CONFIDENCE = 0.75
        private const val STABLE_PARTIAL_SAMPLES = 3_840L // 240ms @ 16kHz
        private const val RESUME_COOLDOWN_MS = 2_000L

        private const val ACTION_STOP = "labs.hongducdev.magickit.ACTION_STOP_OK_GOOGLE"
        const val ACTION_ASSISTANT_STARTED = "labs.hongducdev.magickit.ACTION_OK_GOOGLE_STARTED"
        const val ACTION_ASSISTANT_CLOSED = "labs.hongducdev.magickit.ACTION_OK_GOOGLE_CLOSED"

        @Volatile
        private var cachedModel: Model? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _statusText = MutableStateFlow("")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        fun hasAudioPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            if (!hasAudioPermission(context)) return
            context.startForegroundService(Intent(context, OkGoogleVoiceService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, OkGoogleVoiceService::class.java).setAction(ACTION_STOP))
        }

        fun notifyAssistantEvent(context: Context, action: String, sessionId: Long) {
            if (sessionId == 0L || !_isRunning.value) return
            runCatching {
                context.startService(
                    Intent(context, OkGoogleVoiceService::class.java)
                        .setAction(action)
                        .putExtra(AssistTriggerActivity.EXTRA_SESSION_ID, sessionId),
                )
            }
        }
    }
}
