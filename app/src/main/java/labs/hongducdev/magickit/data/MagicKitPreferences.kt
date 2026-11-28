package labs.hongducdev.magickit.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import labs.hongducdev.magickit.core.honor.GlowPalette
import labs.hongducdev.magickit.core.honor.TriggerMode
import labs.hongducdev.magickit.utils.AppHapticMode

private val Context.magicKitDataStore by preferencesDataStore(name = "magickit_prefs")

data class MagicKitSettings(
    val navHoldEnabled: Boolean = false,
    val okGoogleEnabled: Boolean = false,
    val holdDurationMs: Int = 350,
    val barWidthDp: Int = 124,
    val barHeightDp: Int = 22,
    val glowPalette: GlowPalette = GlowPalette.GOOGLE_AURORA,
    val triggerMode: TriggerMode = TriggerMode.CIRCLE_TO_SEARCH,
    val hapticsEnabled: Boolean = true,
    val hapticMode: AppHapticMode = AppHapticMode.ENABLED,
    val onboardingCompleted: Boolean = false,
    val magicOsLaunchConfirmed: Boolean = false,
    val lastUpdateCheckEpochMs: Long = 0L,
    val skippedUpdateVersionCode: Int = 0,
    val skippedUpdateVersionName: String = "",
    val pendingUpdateManifestJson: String = "",
)

class MagicKitPreferences(private val context: Context) {

    val settingsFlow: Flow<MagicKitSettings> = context.magicKitDataStore.data.map { prefs ->
        MagicKitSettings(
            navHoldEnabled = prefs[KEY_NAV_HOLD_ENABLED] ?: false,
            okGoogleEnabled = prefs[KEY_OK_GOOGLE_ENABLED] ?: false,
            holdDurationMs = (prefs[KEY_HOLD_DURATION_MS] ?: 350).coerceIn(200, 700),
            barWidthDp = (prefs[KEY_BAR_WIDTH_DP] ?: 124).coerceIn(60, 220),
            barHeightDp = (prefs[KEY_BAR_HEIGHT_DP] ?: 22).coerceIn(14, 40),
            glowPalette = prefs[KEY_GLOW_PALETTE]?.let { runCatching { GlowPalette.valueOf(it) }.getOrNull() }
                ?: GlowPalette.GOOGLE_AURORA,
            triggerMode = prefs[KEY_TRIGGER_MODE]?.let { runCatching { TriggerMode.valueOf(it) }.getOrNull() }
                ?: TriggerMode.CIRCLE_TO_SEARCH,
            hapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: true,
            hapticMode = prefs[KEY_HAPTIC_MODE]?.let { runCatching { AppHapticMode.valueOf(it) }.getOrNull() }
                ?: AppHapticMode.ENABLED,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            magicOsLaunchConfirmed = prefs[KEY_MAGICOS_LAUNCH_CONFIRMED] ?: false,
            lastUpdateCheckEpochMs = prefs[KEY_LAST_UPDATE_CHECK_MS] ?: 0L,
            skippedUpdateVersionCode = prefs[KEY_SKIPPED_UPDATE_VERSION_CODE] ?: 0,
            skippedUpdateVersionName = prefs[KEY_SKIPPED_UPDATE_VERSION_NAME] ?: "",
            pendingUpdateManifestJson = prefs[KEY_PENDING_UPDATE_MANIFEST_JSON] ?: "",
        )
    }

    suspend fun setNavHoldEnabled(enabled: Boolean) {
        context.magicKitDataStore.edit { it[KEY_NAV_HOLD_ENABLED] = enabled }
    }

    suspend fun setOkGoogleEnabled(enabled: Boolean) {
        context.magicKitDataStore.edit { it[KEY_OK_GOOGLE_ENABLED] = enabled }
    }

    suspend fun setHoldDurationMs(ms: Int) {
        context.magicKitDataStore.edit { it[KEY_HOLD_DURATION_MS] = ms.coerceIn(200, 700) }
    }

    suspend fun setBarWidthDp(dp: Int) {
        context.magicKitDataStore.edit { it[KEY_BAR_WIDTH_DP] = dp.coerceIn(60, 220) }
    }

    suspend fun setGlowPalette(palette: GlowPalette) {
        context.magicKitDataStore.edit { it[KEY_GLOW_PALETTE] = palette.name }
    }

    suspend fun setTriggerMode(mode: TriggerMode) {
        context.magicKitDataStore.edit { it[KEY_TRIGGER_MODE] = mode.name }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.magicKitDataStore.edit { it[KEY_HAPTICS_ENABLED] = enabled }
    }

    suspend fun setHapticMode(mode: AppHapticMode) {
        context.magicKitDataStore.edit { it[KEY_HAPTIC_MODE] = mode.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.magicKitDataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setMagicOsLaunchConfirmed(confirmed: Boolean) {
        context.magicKitDataStore.edit { it[KEY_MAGICOS_LAUNCH_CONFIRMED] = confirmed }
    }

    suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        context.magicKitDataStore.edit { it[KEY_LAST_UPDATE_CHECK_MS] = epochMs }
    }

    suspend fun setSkippedUpdate(versionCode: Int, versionName: String) {
        context.magicKitDataStore.edit {
            it[KEY_SKIPPED_UPDATE_VERSION_CODE] = versionCode
            it[KEY_SKIPPED_UPDATE_VERSION_NAME] = versionName
        }
    }

    suspend fun setPendingUpdateManifestJson(rawJson: String) {
        context.magicKitDataStore.edit { it[KEY_PENDING_UPDATE_MANIFEST_JSON] = rawJson }
    }

    companion object {
        private val KEY_NAV_HOLD_ENABLED = booleanPreferencesKey("nav_hold_enabled")
        private val KEY_OK_GOOGLE_ENABLED = booleanPreferencesKey("ok_google_enabled")
        private val KEY_HOLD_DURATION_MS = intPreferencesKey("hold_duration_ms")
        private val KEY_BAR_WIDTH_DP = intPreferencesKey("bar_width_dp")
        private val KEY_BAR_HEIGHT_DP = intPreferencesKey("bar_height_dp")
        private val KEY_GLOW_PALETTE = stringPreferencesKey("glow_palette")
        private val KEY_TRIGGER_MODE = stringPreferencesKey("trigger_mode")
        private val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        private val KEY_HAPTIC_MODE = stringPreferencesKey("haptic_mode")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_MAGICOS_LAUNCH_CONFIRMED = booleanPreferencesKey("magicos_launch_confirmed")
        private val KEY_LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        private val KEY_SKIPPED_UPDATE_VERSION_CODE = intPreferencesKey("skipped_update_version_code")
        private val KEY_SKIPPED_UPDATE_VERSION_NAME = stringPreferencesKey("skipped_update_version_name")
        private val KEY_PENDING_UPDATE_MANIFEST_JSON = stringPreferencesKey("pending_update_manifest_json")
    }
}
