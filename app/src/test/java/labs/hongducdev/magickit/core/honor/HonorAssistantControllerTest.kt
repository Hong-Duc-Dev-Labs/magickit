package labs.hongducdev.magickit.core.honor

import kotlinx.coroutines.test.runTest
import labs.hongducdev.magickit.core.adb.AdbShellResult
import labs.hongducdev.magickit.core.adb.ShellExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HonorAssistantControllerTest {

    private class FakeShell(
        private val response: AdbShellResult = AdbShellResult(0, ""),
    ) : ShellExecutor {
        val commands = mutableListOf<String>()
        override suspend fun exec(command: String): AdbShellResult {
            commands += command
            return response
        }
    }

    @Test
    fun `parseStateOutput parses Honor default YOYO state`() {
        val raw = """
            YOYO_DISABLED=0
            GOOGLE_INSTALLED=1
            VIS=com.hihonor.magicvoice/com.hihonor.magicvoice.voiceui.service.MagicVoiceInteractionService
            SCREENSHOT=0
            STRUCTURE=0
            NAV_HOLD=1
        """.trimIndent()

        val state = HonorAssistantController.parseStateOutput(raw)
        assertTrue(state.isLoaded)
        assertTrue(state.yoyoEnabled)
        assertTrue(state.googleInstalled)
        assertEquals(AssistantProvider.YOYO, state.assistantProvider)
        assertFalse(state.isGoogleModeActive)
        assertTrue(state.honorNavHoldEnabled)
    }

    @Test
    fun `parseStateOutput parses Google active and YOYO disabled state`() {
        val raw = """
            YOYO_DISABLED=1
            GOOGLE_INSTALLED=1
            VIS=com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService
            SCREENSHOT=1
            STRUCTURE=1
            NAV_HOLD=0
        """.trimIndent()

        val state = HonorAssistantController.parseStateOutput(raw)
        assertFalse(state.yoyoEnabled)
        assertEquals(AssistantProvider.GOOGLE, state.assistantProvider)
        assertTrue(state.isGoogleModeActive)
        assertFalse(state.honorNavHoldEnabled)
    }

    @Test
    fun `setYoyoEnabled uses disable-user and enable without uninstall`() = runTest {
        val shell = FakeShell()
        val controller = HonorAssistantController(shell)

        controller.setYoyoEnabled(false)
        controller.setYoyoEnabled(true)

        assertEquals("pm disable-user --user 0 com.hihonor.magicvoice", shell.commands[0])
        assertEquals("pm enable com.hihonor.magicvoice", shell.commands[1])
    }

    @Test
    fun `setGoogleMode grants WRITE_SECURE_SETTINGS and enables contextual search`() = runTest {
        val shell = FakeShell()
        val controller = HonorAssistantController(shell)

        controller.setGoogleMode(true)
        val cmd = shell.commands.single()
        assertTrue(cmd.contains("pm grant labs.hongducdev.magickit android.permission.WRITE_SECURE_SETTINGS"))
        assertTrue(cmd.contains("settings put secure search_all_entrypoints_enabled 1"))
        assertTrue(cmd.contains("settings put secure contextual_search_package com.google.android.googlequicksearchbox"))
    }

    @Test
    fun `restoreHonorDefaults re-enables YOYO and restores nav hold`() = runTest {
        val shell = FakeShell()
        val controller = HonorAssistantController(shell)

        controller.restoreHonorDefaults()
        val cmd = shell.commands.single()
        assertTrue(cmd.contains("pm enable com.hihonor.magicvoice"))
        assertTrue(cmd.contains("hw_long_home_voice_assistant 1"))
        assertTrue(cmd.contains("search_all_entrypoints_enabled 0"))
    }
}
