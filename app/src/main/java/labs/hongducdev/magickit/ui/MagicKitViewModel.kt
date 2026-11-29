package labs.hongducdev.magickit.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.core.adb.AdbConnectionState
import labs.hongducdev.magickit.core.adb.LocalAdbManager
import labs.hongducdev.magickit.core.adb.WirelessPairingService
import labs.hongducdev.magickit.core.honor.CircleToSearchTrigger
import labs.hongducdev.magickit.core.honor.GlowPalette
import labs.hongducdev.magickit.core.honor.HonorAssistantController
import labs.hongducdev.magickit.core.honor.HonorSystemState
import labs.hongducdev.magickit.core.honor.TriggerMode
import labs.hongducdev.magickit.core.honor.TriggerResult
import labs.hongducdev.magickit.data.MagicKitPreferences
import labs.hongducdev.magickit.data.MagicKitSettings
import labs.hongducdev.magickit.service.AssistantShortcut
import labs.hongducdev.magickit.service.NavBarOverlayService
import labs.hongducdev.magickit.utils.AppHapticMode
import labs.hongducdev.magickit.utils.HapticUtil
import labs.hongducdev.magickit.utils.PermissionAndPowerHelper

data class MagicKitUiState(
    val adbState: AdbConnectionState = AdbConnectionState.Disconnected,
    val systemState: HonorSystemState = HonorSystemState(),
    val settings: MagicKitSettings = MagicKitSettings(),
    val settingsLoaded: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val isNavOverlayRunning: Boolean = false,
    /** "Trợ lý Google" launcher entry is enabled (visible to launchers and shortcut pickers). */
    val assistantShortcutVisible: Boolean = true,
    /** MagicOS double-press power currently opens the "Trợ lý Google" entry. */
    val assistantOnPowerDoubleClick: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val canWriteSecureSettings: Boolean = false,
) {
    val isAdbConnected: Boolean
        get() = adbState is AdbConnectionState.Connected

    /** Disabling/enabling YOYO always runs `pm` over Wireless ADB. */
    val yoyoToggleNeedsAdb: Boolean
        get() = !isAdbConnected

    /**
     * Google mode can be switched ON without ADB when WRITE_SECURE_SETTINGS is already granted and
     * YOYO is already disabled; switching it OFF re-enables YOYO (`pm`) and always needs ADB.
     */
    fun googleToggleNeedsAdb(enable: Boolean): Boolean =
        !isAdbConnected && !(enable && canWriteSecureSettings && !systemState.yoyoEnabled)
}

class MagicKitViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val adb = LocalAdbManager.getInstance(appContext)
    private val controller = HonorAssistantController(adb)
    private val trigger = CircleToSearchTrigger(appContext, adb)
    private val prefs = MagicKitPreferences(appContext)

    private val systemState = MutableStateFlow(HonorAssistantController.readStateLocal(appContext))
    private val canWriteSecureSettings =
        MutableStateFlow(HonorAssistantController.canWriteSecureSettings(appContext))
    private val hasOverlayPermission = MutableStateFlow(Settings.canDrawOverlays(appContext))
    private val assistantShortcut = MutableStateFlow(readAssistantShortcutState())
    private val isBusy = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MagicKitUiState> = combine(
        adb.state,
        systemState,
        prefs.settingsFlow,
        combine(
            hasOverlayPermission,
            NavBarOverlayService.isRunning,
            assistantShortcut,
        ) { overlayPerm, navRunning, shortcut ->
            ServicePermissionsState(overlayPerm, navRunning, shortcut)
        },
        combine(isBusy, statusMessage, canWriteSecureSettings) { busy, msg, wss -> Triple(busy, msg, wss) },
    ) { adbSt, sysSt, set, svc, (busy, msg, wss) ->
        HapticUtil.isAppHapticsEnabled.value = set.hapticsEnabled
        HapticUtil.hapticMode.value = set.hapticMode
        MagicKitUiState(
            adbState = adbSt,
            systemState = sysSt,
            settings = set,
            settingsLoaded = true,
            hasOverlayPermission = svc.hasOverlayPermission,
            isNavOverlayRunning = svc.isNavOverlayRunning,
            assistantShortcutVisible = svc.assistantShortcut.visible,
            assistantOnPowerDoubleClick = svc.assistantShortcut.onPowerDoubleClick,
            isBusy = busy,
            statusMessage = msg,
            canWriteSecureSettings = wss,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MagicKitUiState(),
    )

    private data class ServicePermissionsState(
        val hasOverlayPermission: Boolean,
        val isNavOverlayRunning: Boolean,
        val assistantShortcut: AssistantShortcutState,
    )

    private data class AssistantShortcutState(val visible: Boolean, val onPowerDoubleClick: Boolean)

    private fun readAssistantShortcutState() = AssistantShortcutState(
        visible = AssistantShortcut.isVisible(appContext),
        onPowerDoubleClick = AssistantShortcut.isAssignedToPowerDoubleClick(appContext),
    )

    init {
        autoConnectAndRefresh()
    }

    fun refreshOverlayPermission() {
        refreshLocalSystemState()
        val granted = Settings.canDrawOverlays(appContext)
        hasOverlayPermission.value = granted
        assistantShortcut.value = readAssistantShortcutState()
        if (granted && !NavBarOverlayService.isRunning.value) {
            viewModelScope.launch {
                val settings = prefs.settingsFlow.first()
                if (settings.navHoldEnabled && !NavBarOverlayService.isRunning.value) {
                    NavBarOverlayService.start(appContext)
                }
            }
        }
    }

    fun clearMessage() {
        statusMessage.value = null
    }

    fun onPairingCallback(success: Boolean, message: String) {
        statusMessage.value = message
        if (success) {
            autoConnectAndRefresh()
        }
    }

    fun startNotificationPairing() {
        WirelessPairingService.start(appContext)
        statusMessage.value = "Đã bật thông báo ghép nối — mở Gỡ lỗi không dây để nhập mã 6 số"
        openDeveloperOptions()
    }

    fun pairManual(host: String, portText: String, code: String) {
        val port = portText.trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            statusMessage.value = "Cổng không hợp lệ"
            return
        }
        if (code.trim().length != 6) {
            statusMessage.value = "Mã ghép nối phải gồm đúng 6 chữ số"
            return
        }
        runBusy {
            val res = adb.pair(host.ifBlank { "127.0.0.1" }, port, code.trim())
            if (res.isSuccess) {
                statusMessage.value = "Ghép nối thành công! Đang tự động kết nối..."
                val conn = adb.autoConnect()
                if (conn.isSuccess) {
                    refreshSystemStateInternal()
                    statusMessage.value = "Đã kết nối Wireless ADB thành công"
                } else {
                    statusMessage.value = "Đã ghép nối xong — bấm Kết nối lại hoặc nhập cổng kết nối"
                }
            } else {
                statusMessage.value = res.exceptionOrNull()?.message ?: "Ghép nối thất bại"
            }
        }
    }

    fun connectDirect(host: String, portText: String) {
        val port = portText.trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            statusMessage.value = "Cổng kết nối không hợp lệ"
            return
        }
        runBusy {
            val res = adb.connectDirect(host.ifBlank { "127.0.0.1" }, port)
            if (res.isSuccess) {
                refreshSystemStateInternal()
                statusMessage.value = "Đã kết nối $host:$port"
            } else {
                statusMessage.value = res.exceptionOrNull()?.message ?: "Không kết nối được"
            }
        }
    }

    fun autoConnectAndRefresh() {
        refreshLocalSystemState()
        runBusy {
            val conn = adb.autoConnect()
            if (conn.isSuccess) {
                refreshSystemStateInternal()
            }
        }
    }

    /** Reads YOYO/assistant state from inside the app; works without Wireless ADB. */
    private fun refreshLocalSystemState() {
        systemState.value = HonorAssistantController.readStateLocal(appContext)
        canWriteSecureSettings.value = HonorAssistantController.canWriteSecureSettings(appContext)
    }

    private suspend fun refreshSystemStateInternal() {
        refreshLocalSystemState()
        // Fall back to ADB only when the app could not read the assistant setting itself.
        if (systemState.value.rawVoiceInteractionService.isBlank() && adb.state.value is AdbConnectionState.Connected) {
            controller.readState().onSuccess { systemState.value = it }
        }
    }

    fun setYoyoDisabled(disableYoyo: Boolean) {
        runBusy {
            val res = controller.setYoyoEnabled(enabled = !disableYoyo)
            if (res.isSuccess) {
                refreshSystemStateInternal()
                statusMessage.value = if (disableYoyo) {
                    "Đã tạm tắt YOYO (giữ nguyên dữ liệu, không xóa)"
                } else {
                    "Đã bật lại YOYO AI Agent"
                }
            } else {
                statusMessage.value = res.exceptionOrNull()?.message ?: "Cần kết nối Wireless ADB trước"
            }
        }
    }

    fun setGoogleMode(enabled: Boolean) {
        runBusy {
            if (enabled && !uiState.value.isAdbConnected) {
                val local = HonorAssistantController.enableGoogleModeLocal(appContext)
                refreshSystemStateInternal()
                statusMessage.value = if (local.isSuccess) {
                    "Đã chuyển trợ lý sang Google (không cần Wireless ADB)"
                } else {
                    local.exceptionOrNull()?.message ?: "Cần kết nối Wireless ADB trước"
                }
                return@runBusy
            }
            val res = controller.setGoogleMode(enabled)
            if (res.isSuccess) {
                refreshSystemStateInternal()
                statusMessage.value = if (enabled) {
                    "Đã chuyển trợ lý sang Google & tạm tắt YOYO (không cần Trợ năng)"
                } else {
                    "Đã trả trợ lý về YOYO"
                }
            } else {
                statusMessage.value = res.exceptionOrNull()?.message ?: "Cần kết nối Wireless ADB trước"
            }
        }
    }

    fun setNavHoldEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setNavHoldEnabled(enabled)
            if (enabled) {
                if (Settings.canDrawOverlays(appContext)) {
                    hasOverlayPermission.value = true
                    NavBarOverlayService.start(appContext)
                    statusMessage.value = "Đã bật giữ thanh điều hướng (hiệu ứng glow kiểu YOYO · không dùng Trợ năng)"
                } else {
                    openOverlayPermissionSettings()
                    statusMessage.value = "Hãy cấp quyền 'Hiển thị trên ứng dụng khác' (không dùng Trợ năng)"
                }
            } else {
                NavBarOverlayService.stop(appContext)
                statusMessage.value = "Đã tắt lớp phủ giữ thanh điều hướng"
            }
        }
    }

    fun openGoogleAssistantNow() {
        viewModelScope.launch {
            isBusy.value = true
            val res = trigger.triggerVoiceAssistant()
            isBusy.value = false
            statusMessage.value = when (res) {
                is TriggerResult.Success -> "Đã gọi: ${res.method}"
                is TriggerResult.Failure -> res.reason
            }
        }
    }

    fun setAssistantShortcutVisible(visible: Boolean) {
        AssistantShortcut.setVisible(appContext, visible)
        val state = readAssistantShortcutState()
        assistantShortcut.value = state
        statusMessage.value = when {
            visible -> "Đã hiện \"Trợ lý Google\" trong danh sách ứng dụng"
            state.onPowerDoubleClick ->
                "Đã ẩn \"Trợ lý Google\" — nhấn đúp nút nguồn sẽ không mở được trợ lý cho tới khi hiện lại"
            else -> "Đã ẩn \"Trợ lý Google\" khỏi danh sách ứng dụng"
        }
    }

    /**
     * Toggles the MagicOS double-press power binding to the "Trợ lý Google" entry. The MagicOS
     * shortcut pages are signature-protected, so with WRITE_SECURE_SETTINGS the binding is written
     * directly (saving the user's previous choice first); without it the user is sent to Settings.
     */
    fun toggleAssistantPowerButton() {
        if (!HonorAssistantController.canWriteSecureSettings(appContext)) {
            val opened = runCatching {
                appContext.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            statusMessage.value = if (opened) {
                "Vào Tính năng Trợ năng → Lối tắt & cử chỉ → Nhấn đúp nút nguồn → " +
                    "Mở một ứng dụng cụ thể → Trợ lý Google"
            } else {
                "Không mở được Cài đặt"
            }
            return
        }
        viewModelScope.launch {
            if (AssistantShortcut.isAssignedToPowerDoubleClick(appContext)) {
                statusMessage.value = if (unassignAssistantFromPowerButton()) {
                    "Đã bỏ gán — nhấn đúp nút nguồn trở về thiết lập trước đó"
                } else {
                    "Không ghi được cài đặt nút nguồn"
                }
                return@launch
            }
            if (!AssistantShortcut.isVisible(appContext)) {
                AssistantShortcut.setVisible(appContext, true)
            }
            prefs.savePreviousPowerBinding(AssistantShortcut.readPowerBinding(appContext))
            val ok = AssistantShortcut.assignToPowerDoubleClick(appContext)
            assistantShortcut.value = readAssistantShortcutState()
            statusMessage.value = if (ok && assistantShortcut.value.onPowerDoubleClick) {
                "Đã gán: nhấn đúp nút nguồn để gọi Google Assistant (chạm lại để bỏ gán)"
            } else {
                prefs.clearPreviousPowerBinding()
                "Không ghi được cài đặt nút nguồn — hãy chọn thủ công trong Lối tắt & cử chỉ"
            }
        }
    }

    /** Puts back the double-press power binding saved before assigning; no-op when not assigned. */
    private suspend fun unassignAssistantFromPowerButton(): Boolean {
        if (!AssistantShortcut.isAssignedToPowerDoubleClick(appContext)) return true
        val restore = AssistantShortcut.bindingToRestore(prefs.previousPowerBinding())
        val ok = AssistantShortcut.writePowerBinding(appContext, restore)
        if (ok) prefs.clearPreviousPowerBinding()
        assistantShortcut.value = readAssistantShortcutState()
        return ok
    }

    fun testCircleToSearch() {
        viewModelScope.launch {
            if (NavBarOverlayService.triggerNow(playGlow = true)) {
                return@launch
            }
            isBusy.value = true
            val res = trigger.trigger(uiState.value.settings.triggerMode)
            isBusy.value = false
            statusMessage.value = when (res) {
                is TriggerResult.Success -> "Đã kích hoạt: ${res.method}"
                is TriggerResult.Failure -> res.reason
            }
        }
    }

    fun restoreHonorDefaults() {
        runBusy {
            val res = controller.restoreHonorDefaults()
            if (res.isSuccess) {
                // Only drop MagicKit's own features once the system really is back on YOYO.
                prefs.setNavHoldEnabled(false)
                NavBarOverlayService.stop(appContext)
                unassignAssistantFromPowerButton()
                refreshSystemStateInternal()
                statusMessage.value = "Đã khôi phục toàn bộ mặc định Honor (YOYO đã bật lại)"
            } else {
                statusMessage.value = res.exceptionOrNull()?.message ?: "Cần kết nối Wireless ADB để khôi phục"
            }
        }
    }

    fun setHoldDurationMs(ms: Int) = viewModelScope.launch { prefs.setHoldDurationMs(ms) }
    fun setBarWidthDp(dp: Int) = viewModelScope.launch { prefs.setBarWidthDp(dp) }
    fun setGlowPalette(p: GlowPalette) = viewModelScope.launch { prefs.setGlowPalette(p) }
    fun setTriggerMode(m: TriggerMode) = viewModelScope.launch { prefs.setTriggerMode(m) }
    fun setHapticsEnabled(enabled: Boolean) = viewModelScope.launch { prefs.setHapticsEnabled(enabled) }
    fun setHapticMode(mode: AppHapticMode) = viewModelScope.launch { prefs.setHapticMode(mode) }
    fun setOnboardingCompleted(completed: Boolean) = viewModelScope.launch { prefs.setOnboardingCompleted(completed) }
    fun setMagicOsLaunchConfirmed(confirmed: Boolean) = viewModelScope.launch { prefs.setMagicOsLaunchConfirmed(confirmed) }
    fun setLastUpdateCheckEpochMs(epochMs: Long) = viewModelScope.launch { prefs.setLastUpdateCheckEpochMs(epochMs) }
    fun setSkippedUpdate(versionCode: Int, versionName: String) =
        viewModelScope.launch { prefs.setSkippedUpdate(versionCode, versionName) }
    fun setPendingUpdateManifestJson(rawJson: String) =
        viewModelScope.launch { prefs.setPendingUpdateManifestJson(rawJson) }

    fun openOverlayPermissionSettings() {
        PermissionAndPowerHelper.openOverlayPermissionSettings(appContext)
    }

    fun openDeveloperOptions() {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
            .onFailure {
                val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { appContext.startActivity(fallback) }
            }
    }

    fun openAppDetailsSettings() {
        PermissionAndPowerHelper.openHonorAppLaunchSettings(appContext)
        setMagicOsLaunchConfirmed(true)
    }

    private fun runBusy(block: suspend () -> Unit) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                block()
            } finally {
                isBusy.value = false
            }
        }
    }
}
