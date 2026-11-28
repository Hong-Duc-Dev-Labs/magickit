package labs.hongducdev.magickit.ui.screens

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bluehouse.bada.service.downloads.SaveLocationDisplayName
import dev.bluehouse.bada.service.downloads.SaveLocationPreferences
import dev.bluehouse.bada.service.receiver.AdvertisedDeviceNames
import dev.bluehouse.bada.service.receiver.MdnsVisibilityOverrideHolder
import dev.bluehouse.bada.service.receiver.ReceiverAdvertisementStateHolder
import dev.bluehouse.bada.service.receiver.ReceiverForegroundService
import dev.bluehouse.bada.service.receiver.ReceiverMasterSwitch
import labs.hongducdev.magickit.core.quickshare.QuickShareActions
import labs.hongducdev.magickit.core.quickshare.QuickSharePermissions
import labs.hongducdev.magickit.ui.components.PullTitleHeader
import labs.hongducdev.magickit.ui.components.rememberPullTitleHeaderState
import labs.hongducdev.magickit.ui.core.cards.FeatureCard
import labs.hongducdev.magickit.ui.core.cards.SettingsItem
import labs.hongducdev.magickit.ui.core.containers.RoundedCardContainer
import labs.hongducdev.magickit.ui.quickshare.QuickShareSendActivity

@Composable
fun QuickShareScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val headerState = rememberPullTitleHeaderState()
    val listState = rememberLazyListState()

    val isAlwaysVisible by MdnsVisibilityOverrideHolder.activeFlow.collectAsStateWithLifecycle()
    val isAdvertising by ReceiverAdvertisementStateHolder.advertisingFlow.collectAsStateWithLifecycle()

    var receiverEnabled by remember { mutableStateOf(ReceiverMasterSwitch.isEnabled(context)) }
    var deviceName by remember { mutableStateOf(AdvertisedDeviceNames.resolve(context)) }
    var customName by remember { mutableStateOf(AdvertisedDeviceNames.getCustomName(context) ?: "") }
    var saveLocationLabel by remember { mutableStateOf(resolveSaveFolderLabel(context)) }
    var hasCustomSaveFolder by remember {
        mutableStateOf(SaveLocationPreferences.from(context).getSaveTreeUri() != null)
    }
    var isBluetoothEnabled by remember { mutableStateOf(checkBluetoothEnabled(context)) }
    var statusBanner by rememberSaveable { mutableStateOf<String?>(null) }
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var pendingStartReceiverAfterPerm by rememberSaveable { mutableStateOf(false) }

    fun ensureReceiverStartedIfEnabled() {
        if (ReceiverMasterSwitch.isEnabled(context) &&
            QuickSharePermissions.hasMandatoryDiscoveryPermission(context)
        ) {
            ReceiverForegroundService.start(context)
            // When Bluetooth is off, BLE wake pulses cannot be heard; force mDNS
            // visibility on so same-LAN Quick Share senders can still discover us.
            if (!checkBluetoothEnabled(context) && !MdnsVisibilityOverrideHolder.isActive) {
                MdnsVisibilityOverrideHolder.setAlwaysVisible(true)
            }
        }
    }

    fun refreshLocalState() {
        receiverEnabled = ReceiverMasterSwitch.isEnabled(context)
        deviceName = AdvertisedDeviceNames.resolve(context)
        customName = AdvertisedDeviceNames.getCustomName(context) ?: ""
        val treeUri = SaveLocationPreferences.from(context).getSaveTreeUri()
        hasCustomSaveFolder = treeUri != null
        saveLocationLabel = if (treeUri != null) {
            SaveLocationDisplayName.resolve(context, treeUri)
        } else {
            "Downloads (mặc định)"
        }
        isBluetoothEnabled = checkBluetoothEnabled(context)
        ensureReceiverStartedIfEnabled()
    }

    LaunchedEffect(Unit) {
        ensureReceiverStartedIfEnabled()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshLocalState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshLocalState()
        if (pendingStartReceiverAfterPerm) {
            pendingStartReceiverAfterPerm = false
            if (QuickSharePermissions.hasMandatoryDiscoveryPermission(context)) {
                ReceiverMasterSwitch.from(context).setEnabled(true)
                MdnsVisibilityOverrideHolder.setAlwaysVisible(true)
                ReceiverForegroundService.start(context)
                receiverEnabled = true
                statusBanner = "Đã bật dịch vụ nhận Quick Share và phát hiển thị"
            } else {
                statusBanner = "Cần quyền Thiết bị Wi-Fi lân cận để nhận tệp Quick Share"
            }
        }
    }

    val pickFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val intent = if (uris.size == 1) {
            Intent(context, QuickShareSendActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = context.contentResolver.getType(uris.first()) ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(context, QuickShareSendActivity::class.java).apply {
                action = Intent.ACTION_SEND_MULTIPLE
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(intent)
    }

    val pickSendFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        val intent = Intent(context, QuickShareSendActivity::class.java).apply {
            action = QuickShareActions.ACTION_SEND_FOLDER
            data = treeUri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    val pickSaveFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        runCatching {
            SaveLocationPreferences.from(context).setSaveTreeUri(treeUri)
            refreshLocalState()
            statusBanner = "Đã đổi thư mục lưu sang \"$saveLocationLabel\""
        }.onFailure {
            statusBanner = "Không thể cấp quyền ghi cho thư mục đã chọn"
        }
    }

    val receiverBadge = when {
        !receiverEnabled -> "Đang tắt"
        isAdvertising -> "Đang phát hiển thị"
        else -> "Đang chờ tín hiệu BLE"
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
                title = "Quick Share",
                caption = "$deviceName · $receiverBadge (Core Bada, không cần GMS)",
                state = headerState,
            )
        }

        if (!statusBanner.isNullOrBlank()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.large,
                    onClick = { statusBanner = null },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }

        if (!isBluetoothEnabled) {
            item {
                RoundedCardContainer(title = "Bluetooth đang tắt") {
                    SettingsItem(
                        title = "Bật Bluetooth để máy khác dễ tìm thấy hơn",
                        description = "Quick Share dùng BLE để đánh thức máy nhận và hỗ trợ Wi-Fi Direct khi khác mạng Wi-Fi. Hiện máy chỉ hiển thị qua cùng mạng Wi-Fi.",
                        icon = Icons.Rounded.BluetoothDisabled,
                        valueText = "Bật ngay",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                            }.onFailure {
                                statusBanner = "Hãy bật Bluetooth từ Thanh điều khiển nhanh"
                            }
                        },
                    )
                }
            }
        }

        item {
            RoundedCardContainer(title = "Gửi tệp & thư mục") {
                SettingsItem(
                    title = "Gửi tệp",
                    description = "Chọn một hoặc nhiều tệp để gửi sang Android Quick Share / NearDrop / Windows",
                    icon = Icons.Rounded.UploadFile,
                    onClick = { pickFilesLauncher.launch(arrayOf("*/*")) },
                )
                SettingsItem(
                    title = "Gửi cả thư mục",
                    description = "Giữ nguyên cấu trúc thư mục con trên thiết bị nhận",
                    icon = Icons.Rounded.CreateNewFolder,
                    onClick = { pickSendFolderLauncher.launch(null) },
                )
                SettingsItem(
                    title = "Chia sẻ từ mọi ứng dụng",
                    description = "Mở menu Chia sẻ hệ thống → chọn \"Quick Share (MagicKit)\" để gửi nhanh ảnh, tệp hoặc liên kết",
                    icon = Icons.Rounded.Share,
                    onClick = { pickFilesLauncher.launch(arrayOf("*/*")) },
                )
            }
        }

        item {
            RoundedCardContainer(title = "Nhận tệp") {
                FeatureCard(
                    title = "Bật dịch vụ nhận Quick Share",
                    description = if (receiverEnabled) {
                        "Đang chạy nền — sẵn sàng nhận tệp qua Wi-Fi LAN và Wi-Fi Direct"
                    } else {
                        "Gạt bật để thiết bị khác có thể tìm thấy và gửi tệp cho máy này"
                    },
                    icon = Icons.Rounded.Share,
                    isEnabled = receiverEnabled,
                    hasMoreSettings = false,
                    onToggle = { enabled ->
                        if (enabled) {
                            val missing = QuickSharePermissions.missingPermissions(context)
                            if (missing.isNotEmpty() && !QuickSharePermissions.hasMandatoryDiscoveryPermission(context)) {
                                pendingStartReceiverAfterPerm = true
                                permissionLauncher.launch(missing.toTypedArray())
                            } else {
                                ReceiverMasterSwitch.from(context).setEnabled(true)
                                MdnsVisibilityOverrideHolder.setAlwaysVisible(true)
                                ReceiverForegroundService.start(context)
                                receiverEnabled = true
                                statusBanner = "Đã bật dịch vụ nhận Quick Share và phát hiển thị"
                                if (missing.isNotEmpty()) {
                                    permissionLauncher.launch(missing.toTypedArray())
                                }
                            }
                        } else {
                            ReceiverMasterSwitch.from(context).setEnabled(false)
                            MdnsVisibilityOverrideHolder.setAlwaysVisible(false)
                            ReceiverForegroundService.stop(context)
                            receiverEnabled = false
                            statusBanner = "Đã tắt dịch vụ nhận Quick Share"
                        }
                    },
                    onClick = {},
                )

                FeatureCard(
                    title = "Luôn hiển thị với mọi người",
                    description = "Phát mDNS liên tục ngay cả khi không có tín hiệu BLE từ máy gửi (hữu ích với máy gửi không phát BLE)",
                    icon = Icons.Rounded.Visibility,
                    isEnabled = isAlwaysVisible,
                    isToggleEnabled = receiverEnabled,
                    hasMoreSettings = false,
                    onToggle = { visible ->
                        MdnsVisibilityOverrideHolder.setAlwaysVisible(visible)
                    },
                    onClick = {
                        if (receiverEnabled) {
                            MdnsVisibilityOverrideHolder.setAlwaysVisible(!isAlwaysVisible)
                        } else {
                            statusBanner = "Hãy bật dịch vụ nhận Quick Share trước"
                        }
                    },
                    onDisabledToggleClick = {
                        statusBanner = "Hãy bật dịch vụ nhận Quick Share trước"
                    },
                )

                SettingsItem(
                    title = "Tên thiết bị hiển thị",
                    description = "Tên hiện trên máy gửi Quick Share (tối đa 19 byte UTF-8)",
                    icon = Icons.Rounded.Badge,
                    valueText = deviceName,
                    onClick = { showRenameDialog = true },
                )

                SettingsItem(
                    title = "Thư mục lưu tệp nhận",
                    description = if (hasCustomSaveFolder) {
                        "Chạm để đổi thư mục lưu khác"
                    } else {
                        "Mặc định lưu vào thư mục Downloads của hệ thống"
                    },
                    icon = Icons.Rounded.Folder,
                    valueText = saveLocationLabel,
                    onClick = { pickSaveFolderLauncher.launch(null) },
                )

                if (hasCustomSaveFolder) {
                    SettingsItem(
                        title = "Đặt lại thư mục lưu về Downloads",
                        description = "Trả lại vị trí lưu mặc định của Android",
                        icon = Icons.Rounded.FolderOpen,
                        onClick = {
                            SaveLocationPreferences.from(context).clear()
                            refreshLocalState()
                            statusBanner = "Đã đặt lại thư mục lưu về Downloads"
                        },
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        var draft by rememberSaveable { mutableStateOf(customName.ifBlank { deviceName }) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Tên thiết bị Quick Share") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Để trống để dùng tên mặc định của thiết bị. Giới hạn tối đa 19 byte UTF-8 để tương thích tốt với Quick Share gốc.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text("Tên hiển thị") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AdvertisedDeviceNames.setCustomName(context, draft.trim().ifBlank { null })
                        refreshLocalState()
                        if (receiverEnabled) {
                            ReceiverForegroundService.stop(context)
                            ReceiverForegroundService.start(context)
                        }
                        showRenameDialog = false
                        statusBanner = "Đã cập nhật tên thiết bị: $deviceName"
                    },
                ) {
                    Text("Lưu")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        AdvertisedDeviceNames.clearCustomName(context)
                        refreshLocalState()
                        showRenameDialog = false
                    },
                ) {
                    Text("Mặc định")
                }
            },
        )
    }
}

private fun resolveSaveFolderLabel(context: android.content.Context): String {
    val treeUri = SaveLocationPreferences.from(context).getSaveTreeUri() ?: return "Downloads (mặc định)"
    return SaveLocationDisplayName.resolve(context, treeUri)
}

private fun checkBluetoothEnabled(context: android.content.Context): Boolean {
    val manager = context.getSystemService(BluetoothManager::class.java) ?: return false
    return runCatching { manager.adapter?.isEnabled == true }.getOrDefault(false)
}
