package labs.hongducdev.magickit.ui.quickshare

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.bluehouse.bada.discovery.NearbyPeer
import dev.bluehouse.bada.protocol.connection.OutboundConnectionState
import dev.bluehouse.bada.protocol.endpoint.DeviceType
import dev.bluehouse.bada.protocol.medium.Medium
import labs.hongducdev.magickit.core.quickshare.DocumentTreeFileSourceFactory
import labs.hongducdev.magickit.core.quickshare.QuickSharePermissions
import labs.hongducdev.magickit.core.quickshare.QuickShareSendUiState
import labs.hongducdev.magickit.core.quickshare.QuickShareSenderController
import labs.hongducdev.magickit.core.quickshare.SendBootstrapPlan
import labs.hongducdev.magickit.core.quickshare.SendPayloadResolution
import labs.hongducdev.magickit.core.quickshare.SendPayloadResolver
import labs.hongducdev.magickit.core.quickshare.UriFileSourceFactory
import labs.hongducdev.magickit.ui.theme.MagicKitTheme

class QuickShareSendActivity : ComponentActivity() {

    private var controller: QuickShareSenderController? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        controller?.startDiscovery()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val resolver = SendPayloadResolver(
            fileSourceFactory = UriFileSourceFactory(contentResolver),
            documentTreeFactory = DocumentTreeFileSourceFactory(contentResolver),
        )
        val resolution = resolver.resolve(intent)

        if (resolution is SendPayloadResolution.Payload) {
            val sender = QuickShareSenderController(
                context = this,
                scope = lifecycleScope,
                files = resolution.files,
                texts = resolution.texts,
            )
            controller = sender
            val missing = QuickSharePermissions.missingPermissions(this)
            if (missing.isNotEmpty() && !QuickSharePermissions.hasMandatoryDiscoveryPermission(this)) {
                permissionLauncher.launch(missing.toTypedArray())
            } else {
                sender.startDiscovery()
            }
        }

        setContent {
            MagicKitTheme {
                val activeController = controller
                if (activeController == null) {
                    val message = when (resolution) {
                        SendPayloadResolution.FolderEmpty -> "Thư mục đã chọn không chứa tệp nào."
                        SendPayloadResolution.FolderWalkFailed -> "Không thể đọc nội dung thư mục đã chọn."
                        else -> "Không có tệp hoặc văn bản hợp lệ để gửi qua Quick Share."
                    }
                    UnsupportedPayloadView(message = message, onClose = ::finish)
                } else {
                    val uiState by activeController.uiState.collectAsStateWithLifecycle()
                    QuickShareSendContent(
                        uiState = uiState,
                        onSelectPeer = activeController::selectPeer,
                        onCancelTransfer = activeController::cancelTransfer,
                        onRetry = activeController::retryDiscovery,
                        onClose = ::finish,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        controller?.close()
        controller = null
        super.onDestroy()
    }
}

@Composable
private fun UnsupportedPayloadView(
    message: String,
    onClose: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                        Text("Đóng")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickShareSendContent(
    uiState: QuickShareSendUiState,
    onSelectPeer: (NearbyPeer) -> Unit,
    onCancelTransfer: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Share",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Từ: ${uiState.deviceName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng")
                }
            }

            // Payload summary card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = uiState.payloadTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (uiState.payloadSubtitle.isNotBlank()) {
                        Text(
                            text = uiState.payloadSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (uiState.selectedPeerName == null) {
                PeerPickerSection(
                    peers = uiState.peers,
                    isDiscovering = uiState.isDiscovering,
                    onSelectPeer = onSelectPeer,
                    modifier = Modifier.weight(1f),
                )
            } else {
                TransferStatusSection(
                    uiState = uiState,
                    onCancelTransfer = onCancelTransfer,
                    onRetry = onRetry,
                    onClose = onClose,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PeerPickerSection(
    peers: List<NearbyPeer>,
    isDiscovering: Boolean,
    onSelectPeer: (NearbyPeer) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isDiscovering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
            Text(
                text = if (peers.isEmpty()) {
                    "Đang tìm thiết bị Quick Share lân cận..."
                } else {
                    "Chọn thiết bị nhận (${peers.size})"
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (peers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Hãy đảm bảo Wi-Fi & Bluetooth đều bật và thiết bị nhận đang mở Quick Share ở chế độ hiển thị với mọi người (hoặc cùng mạng Wi-Fi).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(18.dp),
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(peers, key = { it.stableId }) { peer ->
                    val plan = SendBootstrapPlan.resolve(peer)
                    PeerRowCard(
                        peer = peer,
                        subtitle = plan.subtitle,
                        enabled = plan.isConnectable,
                        onClick = { onSelectPeer(peer) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerRowCard(
    peer: NearbyPeer,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val icon = when (peer.endpointInfo?.deviceType) {
        DeviceType.PHONE -> Icons.Rounded.PhoneAndroid
        DeviceType.TABLET -> Icons.Rounded.TabletAndroid
        DeviceType.LAPTOP -> Icons.Rounded.Computer
        else -> Icons.Rounded.Devices
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.displayName(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TransferStatusSection(
    uiState: QuickShareSendUiState,
    onCancelTransfer: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = uiState.connectionState
    val isTerminal = state == OutboundConnectionState.Completed ||
        state is OutboundConnectionState.Rejected ||
        state is OutboundConnectionState.Cancelled ||
        state is OutboundConnectionState.Failed

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Gửi tới ${uiState.selectedPeerName.orEmpty()}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            if (!uiState.routeSubtitle.isNullOrBlank()) {
                val mediumText = if (uiState.activeMedium != null) {
                    "${uiState.routeSubtitle} · ${uiState.activeMedium.name}"
                } else {
                    uiState.routeSubtitle
                }
                Text(
                    text = mediumText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (state) {
                OutboundConnectionState.Idle,
                OutboundConnectionState.Connecting,
                -> {
                    CircularProgressIndicator()
                    Text("Đang kết nối tới thiết bị nhận...", style = MaterialTheme.typography.bodyLarge)
                }

                OutboundConnectionState.Handshaking -> {
                    CircularProgressIndicator()
                    Text("Đang thiết lập mã hóa UKEY2...", style = MaterialTheme.typography.bodyLarge)
                }

                is OutboundConnectionState.AwaitingRemoteAcceptance -> {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "MÃ PIN XÁC NHẬN",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = state.pin,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Text(
                        text = "Đang chờ thiết bị nhận bấm Chấp nhận...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is OutboundConnectionState.Sending -> {
                    val progress = state.progress
                    val fraction = progress.fraction.toFloat()
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Đang gửi ${(fraction * 100).toInt()}% (${QuickShareSenderController.formatBytes(progress.bytesTransferred)} / ${QuickShareSenderController.formatBytes(progress.totalSize)})",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }

                OutboundConnectionState.Completed -> {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Text(
                        text = "Đã gửi thành công!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                is OutboundConnectionState.Rejected -> {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp),
                    )
                    Text("Thiết bị nhận đã từ chối yêu cầu chia sẻ.", style = MaterialTheme.typography.bodyLarge)
                }

                is OutboundConnectionState.Cancelled -> {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Text("Đã hủy truyền tệp.", style = MaterialTheme.typography.bodyLarge)
                }

                is OutboundConnectionState.Failed -> {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = "Gửi thất bại: ${state.reason}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (isTerminal) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state != OutboundConnectionState.Completed) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Tìm lại")
                        }
                    }
                    Button(
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Xong")
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onCancelTransfer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Hủy")
                }
            }
        }
    }
}
