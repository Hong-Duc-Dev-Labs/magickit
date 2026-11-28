package labs.hongducdev.magickit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import labs.hongducdev.magickit.core.honor.GlowPalette
import labs.hongducdev.magickit.core.honor.TriggerMode
import labs.hongducdev.magickit.ui.MagicKitUiState
import labs.hongducdev.magickit.ui.components.PullTitleHeader
import labs.hongducdev.magickit.ui.components.rememberPullTitleHeaderState
import labs.hongducdev.magickit.ui.core.cards.FeatureCard
import labs.hongducdev.magickit.ui.core.cards.SettingsItem
import labs.hongducdev.magickit.ui.core.containers.RoundedCardContainer
import labs.hongducdev.magickit.ui.core.pickers.SegmentedPicker
import labs.hongducdev.magickit.ui.core.sliders.ExpressiveSlider
import labs.hongducdev.magickit.utils.AppHapticMode
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: MagicKitUiState,
    onHoldDurationChange: (Int) -> Unit,
    onBarWidthChange: (Int) -> Unit,
    onGlowPaletteChange: (GlowPalette) -> Unit,
    onTriggerModeChange: (TriggerMode) -> Unit,
    onHapticsEnabledChange: (Boolean) -> Unit,
    onHapticModeChange: (AppHapticMode) -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val headerState = rememberPullTitleHeaderState()
    val listState = rememberLazyListState()
    val settings = uiState.settings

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
                title = "Cài đặt",
                caption = "Cử chỉ, hiệu ứng ánh sáng & hệ thống",
                state = headerState,
            )
        }

        item {
            RoundedCardContainer(title = "Cử chỉ & Hiệu ứng kiểu YOYO") {
                ExpressiveSlider(
                    label = "Thời gian nhấn giữ",
                    value = settings.holdDurationMs.toFloat(),
                    range = 200f..700f,
                    step = 25f,
                    valueFormatted = "${settings.holdDurationMs} ms",
                    onValueChange = { onHoldDurationChange(it.roundToInt()) },
                )

                ExpressiveSlider(
                    label = "Độ rộng vùng chạm đáy",
                    value = settings.barWidthDp.toFloat(),
                    range = 60f..220f,
                    step = 10f,
                    valueFormatted = "${settings.barWidthDp} dp",
                    onValueChange = { onBarWidthChange(it.roundToInt()) },
                )

                PickerCard(
                    title = "Bảng màu ánh sáng viền (AGSL)",
                ) {
                    SegmentedPicker(
                        items = GlowPalette.entries.map { it to it.label },
                        selectedItem = settings.glowPalette,
                        onItemSelected = onGlowPaletteChange,
                    )
                }

                PickerCard(
                    title = "Chế độ kích hoạt Google",
                ) {
                    SegmentedPicker(
                        items = TriggerMode.entries.map { it to it.label },
                        selectedItem = settings.triggerMode,
                        onItemSelected = onTriggerModeChange,
                    )
                }
            }
        }

        item {
            RoundedCardContainer(title = "Phản hồi rung (Haptics)") {
                FeatureCard(
                    title = "Bật phản hồi rung",
                    description = "Rung phản hồi trên mọi công tắc, thanh trượt và khi giữ thanh điều hướng",
                    icon = Icons.Rounded.Vibration,
                    isEnabled = settings.hapticsEnabled,
                    hasMoreSettings = false,
                    onToggle = onHapticsEnabledChange,
                    onClick = { onHapticsEnabledChange(!settings.hapticsEnabled) },
                )
                if (settings.hapticsEnabled) {
                    PickerCard(title = "Cường độ rung") {
                        SegmentedPicker(
                            items = listOf(
                                AppHapticMode.ENABLED to "Tiêu chuẩn",
                                AppHapticMode.STRONGER to "Mạnh hơn",
                            ),
                            selectedItem = if (settings.hapticMode == AppHapticMode.STRONGER) {
                                AppHapticMode.STRONGER
                            } else {
                                AppHapticMode.ENABLED
                            },
                            onItemSelected = onHapticModeChange,
                        )
                    }
                }
            }
        }

        item {
            RoundedCardContainer(title = "Hệ thống MagicOS") {
                SettingsItem(
                    title = "Chống MagicOS giết chạy nền",
                    description = "Mở Thông tin ứng dụng → Pin → Khởi chạy ứng dụng → Quản lý thủ công",
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = onOpenAppDetails,
                )
                SettingsItem(
                    title = "Mở Tùy chọn nhà phát triển",
                    description = "Bật hoặc kiểm tra Gỡ lỗi không dây (Wireless debugging)",
                    icon = Icons.Rounded.DeveloperMode,
                    onClick = onOpenDeveloperOptions,
                )
                SettingsItem(
                    title = "MagicKit v0.1.0",
                    description = "labs.hongducdev.magickit · Google Sans Flex (OFL) · libadb-android · Conscrypt",
                    icon = Icons.Rounded.Info,
                    showChevron = false,
                )
            }
        }
    }
}

@Composable
private fun PickerCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}
