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
import labs.hongducdev.magickit.service.NavBarOverlayService
import labs.hongducdev.magickit.service.OkGoogleVoiceService
import labs.hongducdev.magickit.utils.AppHapticMode
import labs.hongducdev.magickit.utils.HapticUtil

data class MagicKitUiState(
    val adbState: AdbConnectionState = AdbConnectionState.Disconnected,
    val systemState: HonorSystemState = HonorSystemState(),
    val settings: MagicKitSettings = MagicKitSettings(),
    val hasOverlayPermission: Boolean = false,
    val isNavOverlayRunning: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val isOkGoogleRunning: Boolean = false,
    val okGoogleStatus: String = "",
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

class MagicKitViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val adb = LocalAdbManager.getInstance(appContext)
    private val controller = HonorAssistantController(adb)
    private val trigger = CircleToSearchTrigger(appContext, adb)
    private val prefs = MagicKitPreferences(appContext)

    private val systemState = MutableStateFlow(HonorSystemState())
    private val hasOverlayPermission = MutableStateFlow(Settings.canDrawOverlays(appContext))
    private val hasAudioPermission = MutableStateFlow(OkGoogleVoiceService.hasAudioPermission(appContext))
    private val isBusy = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MagicKitUiState> = combine(
        adb.state,
        systemState,
        prefs.settingsFlow,
        combine(
            hasOverlayPermission,
            NavBarOverlayService.isRunning,
            hasAudioPermission,
            OkGoogleVoiceService.isRunning,
            OkGoogleVoiceService.statusText,
        ) { overlayPerm, navRunning, audioPerm, okGoogleRunning, okGoogleStatus ->
            ServicePermissionsState(overlayPerm, navRunning, audioPerm, okGoogleRunning, okGoogleStatus)
        },
        combine(isBusy, statusMessage) { busy, msg -> busy to msg },
    ) { adbSt, sysSt, set, svc, (busy, msg) ->
        HapticUtil.isAppHapticsEnabled.value = set.hapticsEnabled
        HapticUtil.hapticMode.value = set.hapticMode
        MagicKitUiState(
            adbState = adbSt,
            systemState = sysSt,
            settings = set,
            hasOverlayPermission = svc.hasOverlayPermission,
            isNavOverlayRunning = svc.isNavOverlayRunning,
            hasAudioPermission = svc.hasAudioPermission,
            isOkGoogleRunning = svc.isOkGoogleRunning,
            okGoogleStatus = svc.okGoogleStatus,
            isBusy = busy,
            statusMessage = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MagicKitUiState(),
    )

    private data class ServicePermissionsState(
        val hasOverlayPermission: Boolean,
        val isNavOverlayRunning: Boolean,
        val hasAudioPermission: Boolean,
        val isOkGoogleRunning: Boolean,
        val okGoogleStatus: String,
    )

    init {
        autoConnectAndRefresh()
    }

    fun refreshOverlayPermission() {
        val granted = Settings.canDrawOverlays(appContext)
        hasOverlayPermission.value = granted
        hasAudioPermission.value = OkGoogleVoiceService.hasAudioPermission(appContext)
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
        runBusy {
            val conn = adb.autoConnect()
            if (conn.isSuccess) {
                refreshSystemStateInternal()
            }
        }
    }

    private suspend fun refreshSystemStateInternal() {
        val res = controller.readState()
        res.onSuccess { systemState.value = it }
            .onFailure { statusMessage.value = it.message }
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

    fun setOkGoogleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setOkGoogleEnabled(enabled)
            if (enabled) {
                if (OkGoogleVoiceService.hasAudioPermission(appContext)) {
                    hasAudioPermission.value = true
                    OkGoogleVoiceService.start(appContext)
                    statusMessage.value = "Đã bật lắng nghe \"Ok Google / Hey Google\" offline (Vosk)"
                } else {
                    hasAudioPermission.value = false
                    statusMessage.value = "Hãy cấp quyền Micro để MagicKit lắng nghe \"Ok Google\""
                }
            } else {
                OkGoogleVoiceService.stop(appContext)
                statusMessage.value = "Đã tắt lắng nghe \"Ok Google\""
            }
        }
    }

    fun triggerOkGoogleNow() {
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

    fun openVoiceMatchSettings() {
        val candidates = listOf(
            Intent("com.google.android.googlequicksearchbox.action.ASSISTANT_SETTINGS").apply {
                setPackage(HonorAssistantController.GOOGLE_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        val opened = candidates.any { intent ->
            runCatching {
                appContext.startActivity(intent)
                true
            }.getOrDefault(false)
        }
        if (!opened) {
            statusMessage.value = "Không mở được cài đặt Voice Match"
        }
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
            prefs.setNavHoldEnabled(false)
            prefs.setOkGoogleEnabled(false)
            NavBarOverlayService.stop(appContext)
            OkGoogleVoiceService.stop(appContext)
            if (res.isSuccess) {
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

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${appContext.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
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
        val pkg = appContext.packageName
        val honorIntents = listOf(
            Intent().setClassName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
            Intent().setClassName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity",
            ),
            Intent().setClassName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.optimize.process.ProtectActivity",
            ),
            Intent().setClassName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
            },
        )
        honorIntents.any { intent ->
            intent.putExtra("packageName", pkg)
            intent.putExtra("packagename", pkg)
            intent.putExtra("extra_pkgname", pkg)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                appContext.startActivity(intent)
                true
            }.getOrDefault(false)
        }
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
