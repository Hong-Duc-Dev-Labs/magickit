package labs.hongducdev.magickit.core.honor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OkGoogleWakeWordMatcherTest {

    @Test
    fun `matches standard English Ok Google and Hey Google phrases`() {
        assertTrue(OkGoogleWakeWordMatcher.matchesText("Ok Google"))
        assertTrue(OkGoogleWakeWordMatcher.matchesText("OK, Google!"))
        assertTrue(OkGoogleWakeWordMatcher.matchesText("okay google"))
        assertTrue(OkGoogleWakeWordMatcher.matchesText("Hey Google what time is it"))
        assertTrue(OkGoogleWakeWordMatcher.matchesText("Hi Google, mở YouTube"))
    }

    @Test
    fun `matches Vietnamese phonetic variants`() {
        assertTrue(OkGoogleWakeWordMatcher.matchesText("Ô kê Google"))
        assertTrue(OkGoogleWakeWordMatcher.matchesText("Ê Google"))
        assertTrue(OkGoogleWakeWordMatcher.matches(listOf("bình thường", "ok gugo")))
    }

    @Test
    fun `does not trigger on unrelated speech or partial word overlaps`() {
        assertFalse(OkGoogleWakeWordMatcher.matchesText(""))
        assertFalse(OkGoogleWakeWordMatcher.matchesText("Tìm trên Google giúp tôi"))
        assertFalse(OkGoogleWakeWordMatcher.matchesText("book google"))
        assertFalse(OkGoogleWakeWordMatcher.matchesText("ok googleplex"))
        assertFalse(OkGoogleWakeWordMatcher.matches(listOf("xin chào", "thời tiết hôm nay")))
    }

    @Test
    fun `speech gate stays idle on silence and activates with pre-roll on loud speech`() {
        val gate = SpeechGate()
        val silence = ShortArray(1280) { 0 }
        repeat(12) {
            assertNull(gate.prepare(silence, silence.size))
        }
        val loud = ShortArray(1280) { 4_000 }
        val output = gate.prepare(loud, loud.size)
        assertNotNull(output)
        assertTrue(output!!.size > loud.size)
    }

    @Test
    fun `wake level rejects quiet noise and allows speech within window`() {
        val level = WakeLevel()
        val quiet = ShortArray(1280) { 5 }
        level.add(quiet, quiet.size, 1_000L)
        assertFalse(level.allows(sensitivity = 50, nowMs = 1_100L))

        val speech = ShortArray(1280) { 3_000 }
        level.add(speech, speech.size, 1_200L)
        assertTrue(level.allows(sensitivity = 50, nowMs = 1_500L))
        assertFalse(level.allows(sensitivity = 50, nowMs = 3_000L))
    }

    @Test
    fun `vosk wake verifier rejects low confidence or non-exact phrases`() {
        assertTrue(VoskWakeVerifier.isConfidentFinalWords("okay google", listOf(0.95, 0.88)))
        assertFalse(VoskWakeVerifier.isConfidentFinalWords("okay google", listOf(0.90, 0.52)))
        assertFalse(VoskWakeVerifier.isConfidentFinalWords("what okay google", listOf(0.95, 0.95, 0.95)))
        assertTrue(VoskWakeVerifier.isExactWakePhrase("Hey Google"))
        assertFalse(VoskWakeVerifier.isExactWakePhrase("okay google something else"))
    }
}
