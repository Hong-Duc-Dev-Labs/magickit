package labs.hongducdev.magickit.ui

import labs.hongducdev.magickit.core.adb.AdbConnectionState
import labs.hongducdev.magickit.core.honor.HonorSystemState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagicKitUiStateTest {

    private val disconnected = MagicKitUiState(adbState = AdbConnectionState.Disconnected)
    private val yoyoOff = HonorSystemState(yoyoEnabled = false, isLoaded = true)
    private val yoyoOn = HonorSystemState(yoyoEnabled = true, isLoaded = true)

    @Test
    fun `everything is allowed while Wireless ADB is connected`() {
        val state = MagicKitUiState(adbState = AdbConnectionState.Connected("127.0.0.1:5555"))
        assertFalse(state.yoyoToggleNeedsAdb)
        assertFalse(state.googleToggleNeedsAdb(enable = true))
        assertFalse(state.googleToggleNeedsAdb(enable = false))
    }

    @Test
    fun `yoyo toggle always needs Wireless ADB`() {
        assertTrue(disconnected.copy(systemState = yoyoOff, canWriteSecureSettings = true).yoyoToggleNeedsAdb)
    }

    @Test
    fun `google mode can be enabled without ADB once permission is granted and YOYO is off`() {
        val state = disconnected.copy(systemState = yoyoOff, canWriteSecureSettings = true)
        assertFalse(state.googleToggleNeedsAdb(enable = true))
    }

    @Test
    fun `google mode needs ADB when YOYO is still on or permission is missing`() {
        assertTrue(disconnected.copy(systemState = yoyoOn, canWriteSecureSettings = true).googleToggleNeedsAdb(true))
        assertTrue(disconnected.copy(systemState = yoyoOff, canWriteSecureSettings = false).googleToggleNeedsAdb(true))
    }

    @Test
    fun `turning google mode off always needs ADB because YOYO must be re-enabled`() {
        val state = disconnected.copy(systemState = yoyoOff, canWriteSecureSettings = true)
        assertTrue(state.googleToggleNeedsAdb(enable = false))
    }
}
