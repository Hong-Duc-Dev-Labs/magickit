package labs.hongducdev.magickit.core.honor

enum class AssistantProvider {
    GOOGLE,
    YOYO,
    OTHER,
    UNKNOWN,
}

enum class TriggerMode(val label: String) {
    CIRCLE_TO_SEARCH("Circle to Search"),
    GEMINI_OVERLAY("Gemini"),
}

enum class GlowPalette(val label: String) {
    GOOGLE_AURORA("Google"),
    YOYO_CYAN("YOYO"),
    MONOCHROME("Tối giản"),
}

data class HonorSystemState(
    val yoyoEnabled: Boolean = true,
    val assistantProvider: AssistantProvider = AssistantProvider.UNKNOWN,
    val assistScreenshotEnabled: Boolean = false,
    val assistStructureEnabled: Boolean = false,
    val honorNavHoldEnabled: Boolean = true,
    val googleInstalled: Boolean = true,
    val rawVoiceInteractionService: String = "",
    val isLoaded: Boolean = false,
) {
    val isGoogleModeActive: Boolean
        get() = assistantProvider == AssistantProvider.GOOGLE &&
            assistScreenshotEnabled &&
            assistStructureEnabled
}
