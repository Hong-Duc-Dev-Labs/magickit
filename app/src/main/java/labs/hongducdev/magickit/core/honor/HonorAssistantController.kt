package labs.hongducdev.magickit.core.honor

import labs.hongducdev.magickit.core.adb.AdbShellResult
import labs.hongducdev.magickit.core.adb.ShellExecutor

class HonorAssistantController(
    private val shell: ShellExecutor,
) {
    suspend fun readState(): Result<HonorSystemState> {
        val cmd = listOf(
            "echo YOYO_DISABLED=\$(pm list packages -d $YOYO_PACKAGE | grep -c $YOYO_PACKAGE)",
            "echo GOOGLE_INSTALLED=\$(pm list packages $GOOGLE_PACKAGE | grep -c $GOOGLE_PACKAGE)",
            "echo VIS=\$(settings get secure voice_interaction_service)",
            "echo SCREENSHOT=\$(settings get secure assist_screenshot_enabled)",
            "echo STRUCTURE=\$(settings get secure assist_structure_enabled)",
            "echo NAV_HOLD=\$(settings get secure hw_long_home_voice_assistant)",
        ).joinToString("; ")

        val result = shell.exec(cmd)
        if (!result.isSuccess && result.output.isBlank()) {
            return Result.failure(IllegalStateException("Không đọc được trạng thái hệ thống"))
        }
        return Result.success(parseStateOutput(result.output))
    }

    /** Disables or re-enables YOYO without uninstalling so all data remains intact. */
    suspend fun setYoyoEnabled(enabled: Boolean): Result<AdbShellResult> {
        val cmd = if (enabled) {
            "pm enable $YOYO_PACKAGE"
        } else {
            "pm disable-user --user 0 $YOYO_PACKAGE"
        }
        val res = shell.exec(cmd)
        return if (res.isSuccess) Result.success(res)
        else Result.failure(IllegalStateException(res.output.ifBlank { "Lỗi thay đổi trạng thái YOYO" }))
    }

    /**
     * Switches Android ASSISTANT role + voice interaction & screen-context flags.
     * Note: on MagicOS 11 CN, com.hihonor.magicvoice must be disabled before setting
     * voice_interaction_service, otherwise YOYO immediately reverts it within 1 second.
     */
    suspend fun setGoogleMode(enabled: Boolean): Result<AdbShellResult> {
        val cmd = if (enabled) {
            listOf(
                "pm disable-user --user 0 $YOYO_PACKAGE",
                "pm grant $APP_PACKAGE android.permission.WRITE_SECURE_SETTINGS",
                "cmd role add-role-holder --user 0 android.app.role.ASSISTANT $GOOGLE_PACKAGE",
                "settings put secure voice_interaction_service $GOOGLE_VIS",
                "settings put secure assistant $GOOGLE_VIS",
                "settings put secure assist_screenshot_enabled 1",
                "settings put secure assist_structure_enabled 1",
                "settings put secure search_all_entrypoints_enabled 1",
                "settings put secure contextual_search_package $GOOGLE_PACKAGE",
                "settings put secure hw_long_home_voice_assistant 0",
            ).joinToString(" && ")
        } else {
            listOf(
                "pm enable $YOYO_PACKAGE",
                "settings put secure voice_interaction_service $YOYO_VIS",
                "settings delete secure assistant",
                "settings put secure search_all_entrypoints_enabled 0",
                "settings delete secure contextual_search_package",
                "settings put secure hw_long_home_voice_assistant 1",
            ).joinToString(" && ")
        }
        val res = shell.exec(cmd)
        return if (res.isSuccess) Result.success(res)
        else Result.failure(IllegalStateException(res.output.ifBlank { "Lỗi đổi chế độ trợ lý" }))
    }

    suspend fun restoreHonorDefaults(): Result<AdbShellResult> {
        val cmd = listOf(
            "pm enable $YOYO_PACKAGE",
            "settings put secure voice_interaction_service $YOYO_VIS",
            "settings delete secure assistant",
            "settings put secure assist_screenshot_enabled 0",
            "settings put secure assist_structure_enabled 0",
            "settings put secure search_all_entrypoints_enabled 0",
            "settings delete secure contextual_search_package",
            "settings put secure hw_long_home_voice_assistant 1",
        ).joinToString(" && ")
        val res = shell.exec(cmd)
        return if (res.isSuccess) Result.success(res)
        else Result.failure(IllegalStateException(res.output.ifBlank { "Lỗi khôi phục mặc định Honor" }))
    }

    companion object {
        const val APP_PACKAGE = "labs.hongducdev.magickit"
        const val YOYO_PACKAGE = "com.hihonor.magicvoice"
        const val YOYO_VIS = "com.hihonor.magicvoice/com.hihonor.magicvoice.voiceui.service.MagicVoiceInteractionService"
        const val GOOGLE_PACKAGE = "com.google.android.googlequicksearchbox"
        const val GOOGLE_VIS = "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService"

        internal fun parseStateOutput(output: String): HonorSystemState {
            val map = output.lineSequence()
                .mapNotNull { line ->
                    val eq = line.indexOf('=')
                    if (eq > 0) line.substring(0, eq).trim() to line.substring(eq + 1).trim() else null
                }
                .toMap()

            val yoyoDisabled = map["YOYO_DISABLED"] == "1"
            val googleInstalled = map["GOOGLE_INSTALLED"] != "0"
            val vis = map["VIS"].orEmpty()
            val provider = when {
                vis.contains(GOOGLE_PACKAGE) -> AssistantProvider.GOOGLE
                vis.contains(YOYO_PACKAGE) -> AssistantProvider.YOYO
                vis.isNotBlank() && vis != "null" -> AssistantProvider.OTHER
                else -> AssistantProvider.UNKNOWN
            }

            return HonorSystemState(
                yoyoEnabled = !yoyoDisabled,
                assistantProvider = provider,
                assistScreenshotEnabled = map["SCREENSHOT"] == "1",
                assistStructureEnabled = map["STRUCTURE"] == "1",
                honorNavHoldEnabled = map["NAV_HOLD"] != "0",
                googleInstalled = googleInstalled,
                rawVoiceInteractionService = vis,
                isLoaded = true,
            )
        }
    }
}
