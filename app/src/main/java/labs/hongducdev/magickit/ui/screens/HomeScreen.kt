package labs.hongducdev.magickit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import labs.hongducdev.magickit.core.adb.AdbConnectionState
import labs.hongducdev.magickit.core.honor.AssistantProvider
import labs.hongducdev.magickit.ui.MagicKitUiState
import labs.hongducdev.magickit.ui.components.PullTitleHeader
import labs.hongducdev.magickit.ui.components.WirelessPairingDialog
import labs.hongducdev.magickit.ui.components.rememberPullTitleHeaderState
import labs.hongducdev.magickit.ui.core.cards.FeatureCard
import labs.hongducdev.magickit.ui.core.cards.SettingsItem
import labs.hongducdev.magickit.ui.core.containers.RoundedCardContainer

@Composable
fun HomeScreen(
    uiState: MagicKitUiState,
    onRequestNotificationPairing: () -> Unit,
    onManualPair: (String, String, String) -> Unit,
    onDirectConnect: (String, String) -> Unit,
    onAutoConnect: () -> Unit,
    onToggleYoyoDisabled: (Boolean) -> Unit,
    onToggleGoogleMode: (Boolean) -> Unit,
    onToggleNavHold: (Boolean) -> Unit,
    onToggleOkGoogle: (Boolean) -> Unit,
    onOpenVoiceMatchSettings: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onTestCircleToSearch: () -> Unit,
    onTriggerOkGoogleNow: () -> Unit,
    onRestoreHonorDefaults: () -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val headerState = rememberPullTitleHeaderState()
    val listState = rememberLazyListState()
    var showPairingDialog by rememberSaveable { mutableStateOf(false) }
    var showRestoreConfirm by rememberSaveable { mutableStateOf(false) }

    val isAdbConnected = uiState.adbState is AdbConnectionState.Connected
    val adbSummary = when (val st = uiState.adbState) {
        is AdbConnectionState.Connected -> "Đã kết nối (${st.endpoint})"
        AdbConnectionState.Connecting -> "Đang kết nối Wireless ADB..."
        AdbConnectionState.Discovering -> "Đang quét mDNS..."
        AdbConnectionState.Pairing -> "Đang ghép nối..."
        AdbConnectionState.PairingRequired -> "Cần ghép nối 6 số lần đầu"
        AdbConnectionState.Disconnected -> "Chưa kết nối — chạm để ghép nối"
        is AdbConnectionState.Error -> st.message
    }

    val yoyoBadge = if (!uiState.systemState.isLoaded) {
        "Chưa đọc"
    } else if (uiState.systemState.yoyoEnabled) {
        "YOYO: Đang bật"
    } else {
        "YOYO: Đã tạm tắt"
    }

    val assistantBadge = when (uiState.systemState.assistantProvider) {
        AssistantProvider.GOOGLE -> "Trợ lý: Google"
        AssistantProvider.YOYO -> "Trợ lý: YOYO"
        AssistantProvider.OTHER -> "Trợ lý: Khác"
        AssistantProvider.UNKNOWN -> "Trợ lý: Chưa đọc"
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(headerState.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = 150.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            PullTitleHeader(
                title = "MagicKit",
                caption = "Honor MagicOS · $yoyoBadge · $assistantBadge",
                state = headerState,
            )
        }

        if (uiState.isBusy) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        if (!uiState.statusMessage.isNullOrBlank()) {
            item {
                AnimatedVisibility(visible = true) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.large,
                        onClick = onClearMessage,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }

        item {
            RoundedCardContainer(title = "Wireless ADB (Core tích hợp)") {
                SettingsItem(
                    title = "Ghép nối Gỡ lỗi không dây",
                    description = adbSummary,
                    icon = Icons.Rounded.WifiTethering,
                    valueText = if (isAdbConnected) "Sẵn sàng" else "Chưa kết nối",
                    onClick = { showPairingDialog = true },
                )
                SettingsItem(
                    title = "Tự động kết nối lại & đọc trạng thái",
                    description = "Quét cổng Wireless Debugging đang bật trên máy",
                    icon = Icons.Rounded.Refresh,
                    onClick = onAutoConnect,
                )
            }
        }

        item {
            RoundedCardContainer(title = "YOYO & Google Circle to Search") {
                FeatureCard(
                    title = "Tắt YOYO AI Agent",
                    description = "Đóng băng com.hihonor.magicvoice (không xóa, bật lại bất cứ lúc nào)",
                    icon = Icons.Rounded.SmartToy,
                    isEnabled = uiState.systemState.isLoaded && !uiState.systemState.yoyoEnabled,
                    isToggleEnabled = isAdbConnected && !uiState.isBusy,
                    hasMoreSettings = false,
                    onToggle = onToggleYoyoDisabled,
                    onClick = {
                        if (isAdbConnected) onToggleYoyoDisabled(uiState.systemState.yoyoEnabled)
                        else showPairingDialog = true
                    },
                    onDisabledToggleClick = { showPairingDialog = true },
                )

                FeatureCard(
                    title = "Trợ lý Google & CTS",
                    description = "Đổi trợ lý sang Google, bật đọc/chụp màn hình và tắt giữ đáy của YOYO",
                    icon = Icons.Rounded.AutoAwesome,
                    isEnabled = uiState.systemState.isGoogleModeActive,
                    isToggleEnabled = isAdbConnected && !uiState.isBusy,
                    hasMoreSettings = false,
                    onToggle = onToggleGoogleMode,
                    onClick = {
                        if (isAdbConnected) onToggleGoogleMode(!uiState.systemState.isGoogleModeActive)
                        else showPairingDialog = true
                    },
                    onDisabledToggleClick = { showPairingDialog = true },
                )

                FeatureCard(
                    title = "Giữ thanh điều hướng",
                    description = if (uiState.isNavOverlayRunning) {
                        "Đang chạy — giữ đáy màn hình để hiện glow kiểu YOYO (không dùng Trợ năng)"
                    } else if (uiState.hasOverlayPermission) {
                        "Đã có quyền lớp phủ — gạt bật để giữ đáy màn hình gọi Google"
                    } else {
                        "Cần quyền 'Hiển thị trên ứng dụng khác' (an toàn cho app ngân hàng)"
                    },
                    icon = Icons.Rounded.Gesture,
                    isEnabled = uiState.isNavOverlayRunning,
                    hasMoreSettings = true,
                    onToggle = onToggleNavHold,
                    onClick = onOpenOverlayPermission,
                )

                FeatureCard(
                    title = "Gọi rảnh tay Ok Google",
                    description = if (uiState.isOkGoogleRunning) {
                        uiState.okGoogleStatus.ifBlank {
                            "Đang nghe \"Ok Google / Hey Google\" offline — chạm để mở Voice Match"
                        }
                    } else if (uiState.hasAudioPermission) {
                        "Lắng nghe offline (Vosk, không tiếng bíp, hỗ trợ màn hình khóa)"
                    } else {
                        "Cần quyền Micro để lắng nghe khẩu lệnh \"Ok Google / Hey Google\""
                    },
                    icon = Icons.Rounded.Mic,
                    isEnabled = uiState.isOkGoogleRunning,
                    hasMoreSettings = true,
                    onToggle = onToggleOkGoogle,
                    onClick = onOpenVoiceMatchSettings,
                )
            }
        }

        item {
            RoundedCardContainer(title = "Thao tác nhanh") {
                SettingsItem(
                    title = "Thử tìm kiếm màn hình ngay",
                    description = "Chạy hiệu ứng ánh sáng viền và mở ${uiState.settings.triggerMode.label}",
                    icon = Icons.Rounded.Search,
                    onClick = onTestCircleToSearch,
                )
                SettingsItem(
                    title = "Gọi Ok Google ngay",
                    description = "Mở thẳng Google Assistant / Gemini ở chế độ nghe giọng nói",
                    icon = Icons.Rounded.Mic,
                    onClick = onTriggerOkGoogleNow,
                )
                SettingsItem(
                    title = "Quyền hiển thị trên ứng dụng khác",
                    description = "Thay thế hoàn toàn Trợ năng để không bị app ngân hàng chặn",
                    icon = Icons.Rounded.PhonelinkSetup,
                    valueText = if (uiState.hasOverlayPermission) "Đã cấp quyền" else "Chưa cấp",
                    onClick = onOpenOverlayPermission,
                )
                SettingsItem(
                    title = "Khôi phục mặc định Honor",
                    description = "Bật lại YOYO và trả toàn bộ cài đặt trợ lý về nguyên bản",
                    icon = Icons.Rounded.RestartAlt,
                    onClick = { showRestoreConfirm = true },
                )
            }
        }
    }

    if (showPairingDialog) {
        WirelessPairingDialog(
            onDismiss = { showPairingDialog = false },
            onStartNotificationPairing = onRequestNotificationPairing,
            onManualPair = onManualPair,
            onDirectConnect = onDirectConnect,
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Khôi phục mặc định Honor?") },
            text = {
                Text("MagicKit sẽ bật lại YOYO AI Agent, trả trợ lý mặc định về YOYO và tắt cử chỉ thanh điều hướng của MagicKit.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreConfirm = false
                        onRestoreHonorDefaults()
                    },
                ) {
                    Text("Khôi phục")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Hủy")
                }
            },
        )
    }
}
