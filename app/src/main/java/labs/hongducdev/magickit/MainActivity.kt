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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import labs.hongducdev.magickit.core.adb.WirelessPairingService
import labs.hongducdev.magickit.ui.MagicKitViewModel
import labs.hongducdev.magickit.ui.app.EssentialsAppShell
import labs.hongducdev.magickit.ui.app.ShellTab
import labs.hongducdev.magickit.ui.screens.HomeScreen
import labs.hongducdev.magickit.ui.screens.SettingsScreen
import labs.hongducdev.magickit.ui.theme.MagicKitTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MagicKitViewModel by viewModels()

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

        setContent {
            MagicKitTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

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
                                onOpenAppDetails = viewModel::openAppDetailsSettings,
                                onOpenDeveloperOptions = viewModel::openDeveloperOptions,
                                contentPadding = padding,
                            )
                        },
                    ),
                )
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
