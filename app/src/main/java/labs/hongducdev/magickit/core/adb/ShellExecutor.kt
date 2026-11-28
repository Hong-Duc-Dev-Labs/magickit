package labs.hongducdev.magickit.core.adb

data class AdbShellResult(
    val exitCode: Int,
    val output: String,
) {
    val isSuccess: Boolean get() = exitCode == 0
}

sealed interface AdbConnectionState {
    data object Disconnected : AdbConnectionState
    data object Discovering : AdbConnectionState
    data object Pairing : AdbConnectionState
    data object Connecting : AdbConnectionState
    data class Connected(val endpoint: String) : AdbConnectionState
    data object PairingRequired : AdbConnectionState
    data class Error(val message: String) : AdbConnectionState
}

interface ShellExecutor {
    suspend fun exec(command: String): AdbShellResult
}

internal object ShellExitParser {
    const val SENTINEL = "__MAGICKIT_EXIT_CODE__:"

    fun wrapCommand(command: String): String =
        "($command) 2>&1; printf '\\n${SENTINEL}%d\\n' \$?"

    fun parse(rawOutput: String): AdbShellResult {
        val markerIdx = rawOutput.lastIndexOf(SENTINEL)
        if (markerIdx < 0) {
            return AdbShellResult(exitCode = 0, output = rawOutput.trim())
        }
        val body = rawOutput.substring(0, markerIdx).trim()
        val codeStr = rawOutput.substring(markerIdx + SENTINEL.length).trim().lineSequence().firstOrNull().orEmpty()
        val code = codeStr.toIntOrNull() ?: -1
        return AdbShellResult(exitCode = code, output = body)
    }
}
