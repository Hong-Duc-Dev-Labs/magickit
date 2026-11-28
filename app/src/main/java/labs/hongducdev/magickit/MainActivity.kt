package labs.hongducdev.magickit

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.core.adb.WirelessPairingService
import labs.hongducdev.magickit.ui.MagicKitViewModel
import labs.hongducdev.magickit.ui.app.EssentialsAppShell
import labs.hongducdev.magickit.ui.app.ShellTab
import labs.hongducdev.magickit.ui.components.AppUpdateSheet
import labs.hongducdev.magickit.ui.screens.HomeScreen
import labs.hongducdev.magickit.ui.screens.QuickShareScreen
import labs.hongducdev.magickit.ui.screens.SettingsScreen
import labs.hongducdev.magickit.ui.screens.onboarding.OnboardingScreen
import labs.hongducdev.magickit.ui.screens.onboarding.OnboardingStep
import labs.hongducdev.magickit.ui.theme.MagicKitTheme
import labs.hongducdev.magickit.update.ApkDownloadState
import labs.hongducdev.magickit.update.AppUpdateManager
import labs.hongducdev.magickit.update.AppUpdateManifest
import labs.hongducdev.magickit.update.UpdateCheckResult

class MainActivity : ComponentActivity() {

    private val viewModel: MagicKitViewModel by viewModels()
    private val updateManager = AppUpdateManager()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // Proceed with pairing notification regardless; user can also use manual fallback
        viewModel.startNotificationPairing()
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.setOkGoogleEnabled(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handlePairingResultIntent(intent)

        val appContext = applicationContext

        setContent {
            MagicKitTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                if (!uiState.settingsLoaded) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                    return@MagicKitTheme
                }

                val scope = rememberCoroutineScope()
                val settings = uiState.settings

                var manualOnboardingStep by remember { mutableStateOf<OnboardingStep?>(null) }
                val showOnboarding = !settings.onboardingCompleted || manualOnboardingStep != null

                var updateSheetManifest by remember { mutableStateOf<AppUpdateManifest?>(null) }
                var updateDownloadState by remember { mutableStateOf<ApkDownloadState>(ApkDownloadState.Idle) }
                var updateDownloadJob by remember { mutableStateOf<Job?>(null) }
                var isCheckingUpdate by remember { mutableStateOf(false) }
                var updateStatusText by remember { mutableStateOf<String?>(null) }

                val runManualUpdateCheck: () -> Unit = {
                    scope.launch {
                        isCheckingUpdate = true
                        updateStatusText = "Đang kiểm tra bản phát hành mới..."
                        when (val result = updateManager.checkForUpdate()) {
                            is UpdateCheckResult.UpdateAvailable -> {
                                viewModel.setLastUpdateCheckEpochMs(System.currentTimeMillis())
                                updateStatusText = "Có bản mới v${result.manifest.versionName}"
                                updateDownloadJob?.cancel()
                                updateDownloadState = ApkDownloadState.Idle
                                updateSheetManifest = result.manifest
                            }
                            is UpdateCheckResult.UpToDate -> {
                                viewModel.setLastUpdateCheckEpochMs(System.currentTimeMillis())
                                updateStatusText = "Bạn đang dùng bản mới nhất (v${result.currentVersionName})"
                            }
                            is UpdateCheckResult.Error -> {
                                updateStatusText = result.message
                            }
                        }
                        isCheckingUpdate = false
                    }
                }

                LaunchedEffect(settings.onboardingCompleted) {
                    if (!settings.onboardingCompleted) return@LaunchedEffect

                    val pendingManifest = updateManager.decodeManifestOrNull(settings.pendingUpdateManifestJson)
                    if (pendingManifest != null) {
                        val isStillNewer = if (pendingManifest.versionCode > 0) {
                            pendingManifest.versionCode > BuildConfig.VERSION_CODE
                        } else {
                            AppUpdateManager.compareSemver(pendingManifest.versionName, BuildConfig.VERSION_NAME) > 0
                        }
                        if (!isStillNewer) {
                            viewModel.setPendingUpdateManifestJson("")
                        } else {
                            val cachedApk = updateManager.findVerifiedCachedApk(appContext, pendingManifest)
                            if (cachedApk != null) {
                                updateSheetManifest = pendingManifest
                                updateDownloadState = ApkDownloadState.ReadyToInstall(cachedApk, pendingManifest)
                                return@LaunchedEffect
                            } else {
                                viewModel.setPendingUpdateManifestJson("")
                            }
                        }
                    }

                    val now = System.currentTimeMillis()
                    val shouldCheckSilently =
                        now < settings.lastUpdateCheckEpochMs ||
                            now - settings.lastUpdateCheckEpochMs >= AppUpdateManager.SILENT_CHECK_INTERVAL_MS
                    if (shouldCheckSilently) {
                        when (val result = updateManager.checkForUpdate()) {
                            is UpdateCheckResult.UpdateAvailable -> {
                                viewModel.setLastUpdateCheckEpochMs(now)
                                val isSkipped =
                                    (result.manifest.versionCode > 0 &&
                                        result.manifest.versionCode == settings.skippedUpdateVersionCode) ||
                                        (result.manifest.versionName.isNotBlank() &&
                                            result.manifest.versionName == settings.skippedUpdateVersionName)
                                if (!isSkipped) {
                                    updateDownloadState = ApkDownloadState.Idle
                                    updateSheetManifest = result.manifest
                                }
                            }
                            is UpdateCheckResult.UpToDate -> {
                                viewModel.setLastUpdateCheckEpochMs(now)
                            }
                            is UpdateCheckResult.Error -> Unit
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    EssentialsAppShell(
                        tabs = listOf(
                            ShellTab(
                                title = "MagicKit",
                                icon = Icons.Rounded.AutoAwesome,
                            ) { padding ->
                                HomeScreen(
                                    uiState = uiState,
                                    onRequestNotificationPairing = { requestPairingWithNotification() },
                                    onManualPair = viewModel::pairManual,
                                    onDirectConnect = viewModel::connectDirect,
                                    onAutoConnect = viewModel::autoConnectAndRefresh,
                                    onToggleYoyoDisabled = viewModel::setYoyoDisabled,
                                    onToggleGoogleMode = viewModel::setGoogleMode,
                                    onToggleNavHold = viewModel::setNavHoldEnabled,
                                    onToggleOkGoogle = ::handleToggleOkGoogle,
                                    onOpenVoiceMatchSettings = viewModel::openVoiceMatchSettings,
                                    onOpenOverlayPermission = viewModel::openOverlayPermissionSettings,
                                    onTestCircleToSearch = viewModel::testCircleToSearch,
                                    onTriggerOkGoogleNow = viewModel::triggerOkGoogleNow,
                                    onRestoreHonorDefaults = viewModel::restoreHonorDefaults,
                                    onClearMessage = viewModel::clearMessage,
                                    contentPadding = padding,
                                )
                            },
                            ShellTab(
                                title = "Quick Share",
                                icon = Icons.Rounded.Share,
                            ) { padding ->
                                QuickShareScreen(contentPadding = padding)
                            },
                            ShellTab(
                                title = "Cài đặt",
                                icon = Icons.Rounded.Tune,
                            ) { padding ->
                                SettingsScreen(
                                    uiState = uiState,
                                    onHoldDurationChange = viewModel::setHoldDurationMs,
                                    onBarWidthChange = viewModel::setBarWidthDp,
                                    onGlowPaletteChange = viewModel::setGlowPalette,
                                    onTriggerModeChange = viewModel::setTriggerMode,
                                    onHapticsEnabledChange = viewModel::setHapticsEnabled,
                                    onHapticModeChange = viewModel::setHapticMode,
                                    onOpenPermissionStarter = {
                                        manualOnboardingStep = OnboardingStep.PERMISSIONS
                                    },
                                    onOpenDeveloperOptions = viewModel::openDeveloperOptions,
                                    updateStatusText = updateStatusText,
                                    isCheckingUpdate = isCheckingUpdate,
                                    onCheckForUpdate = runManualUpdateCheck,
                                    contentPadding = padding,
                                )
                            },
                        ),
                    )

                    AnimatedVisibility(
                        visible = showOnboarding,
                        enter = fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 6 },
                        exit = fadeOut(tween(220)) + slideOutVertically(tween(260)) { it / 4 },
                    ) {
                        OnboardingScreen(
                            magicOsLaunchConfirmed = settings.magicOsLaunchConfirmed,
                            initialStep = manualOnboardingStep ?: OnboardingStep.WELCOME,
                            onMagicOsLaunchOpened = {
                                viewModel.setMagicOsLaunchConfirmed(true)
                            },
                            onFinished = {
                                manualOnboardingStep = null
                                viewModel.setOnboardingCompleted(true)
                                viewModel.refreshOverlayPermission()
                            },
                        )
                    }
                }

                val pendingUpdate = updateSheetManifest
                if (pendingUpdate != null) {
                    AppUpdateSheet(
                        manifest = pendingUpdate,
                        downloadState = updateDownloadState,
                        onStartDownload = {
                            updateDownloadJob?.cancel()
                            updateDownloadJob = scope.launch {
                                updateManager.downloadAndVerifyApk(appContext, pendingUpdate).collect { state ->
                                    updateDownloadState = state
                                    if (state is ApkDownloadState.ReadyToInstall) {
                                        viewModel.setPendingUpdateManifestJson(
                                            updateManager.encodeManifest(pendingUpdate),
                                        )
                                    }
                                }
                            }
                        },
                        onCancelDownload = {
                            updateDownloadJob?.cancel()
                            updateDownloadJob = null
                            updateDownloadState = ApkDownloadState.Idle
                        },
                        onSkipVersion = {
                            updateDownloadJob?.cancel()
                            updateDownloadJob = null
                            updateDownloadState = ApkDownloadState.Idle
                            updateSheetManifest = null
                            viewModel.setPendingUpdateManifestJson("")
                            viewModel.setSkippedUpdate(pendingUpdate.versionCode, pendingUpdate.versionName)
                        },
                        onDismiss = {
                            updateDownloadJob?.cancel()
                            updateDownloadJob = null
                            updateDownloadState = ApkDownloadState.Idle
                            updateSheetManifest = null
                            viewModel.setPendingUpdateManifestJson("")
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshOverlayPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePairingResultIntent(intent)
    }

    private fun handlePairingResultIntent(intent: Intent?) {
        val message = intent?.getStringExtra(WirelessPairingService.EXTRA_PAIRING_RESULT_MESSAGE) ?: return
        val success = intent.getBooleanExtra(WirelessPairingService.EXTRA_PAIRING_RESULT_SUCCESS, false)
        intent.removeExtra(WirelessPairingService.EXTRA_PAIRING_RESULT_MESSAGE)
        intent.removeExtra(WirelessPairingService.EXTRA_PAIRING_RESULT_SUCCESS)
        viewModel.onPairingCallback(success, message)
    }

    private fun requestPairingWithNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startNotificationPairing()
        }
    }

    private fun handleToggleOkGoogle(enabled: Boolean) {
        if (!enabled) {
            viewModel.setOkGoogleEnabled(false)
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            viewModel.setOkGoogleEnabled(true)
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
