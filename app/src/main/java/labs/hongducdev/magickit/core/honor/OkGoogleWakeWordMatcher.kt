package labs.hongducdev.magickit.core.honor

import java.text.Normalizer
import java.util.Locale

/**
 * Matches "Ok Google" / "Hey Google" wake phrases from SpeechRecognizer partial or final results.
 */
object OkGoogleWakeWordMatcher {

    private val wakePhrases = listOf(
        "ok google",
        "okay google",
        "hey google",
        "hi google",
        "o k google",
        "o ke google",
        "oke google",
        "ok gugo",
        "ok gu go",
        "hey gugo",
        "e google",
    )

    fun matches(candidates: Collection<String>): Boolean =
        candidates.any { matchesText(it) }

    fun matchesText(raw: String): Boolean {
        if (raw.isBlank()) return false
        val normalized = normalize(raw)
        return wakePhrases.any { phrase -> containsPhrase(normalized, phrase) }
    }

    internal fun normalize(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val withoutDiacritics = decomposed.replace(DIACRITICS_REGEX, "")
            .replace('đ', 'd')
        return withoutDiacritics
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private fun containsPhrase(normalized: String, phrase: String): Boolean {
        val idx = normalized.indexOf(phrase)
        if (idx < 0) return false
        val startOk = idx == 0 || normalized[idx - 1] == ' '
        val endIdx = idx + phrase.length
        val endOk = endIdx == normalized.length || normalized[endIdx] == ' '
        return startOk && endOk
    }

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
}
