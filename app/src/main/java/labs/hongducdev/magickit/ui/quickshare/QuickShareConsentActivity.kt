package labs.hongducdev.magickit.ui.quickshare

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.bluehouse.bada.protocol.connection.InboundConnection
import dev.bluehouse.bada.protocol.connection.InboundConnectionState
import dev.bluehouse.bada.protocol.connection.ReceivedItem
import dev.bluehouse.bada.protocol.connection.TransferItem
import dev.bluehouse.bada.service.receiver.consent.ConsentIntents
import dev.bluehouse.bada.service.receiver.consent.ConsentModalRegistry
import dev.bluehouse.bada.service.receiver.consent.ConsentRegistry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.core.quickshare.QuickShareSenderController
import labs.hongducdev.magickit.ui.theme.MagicKitTheme

class QuickShareConsentActivity : ComponentActivity() {

    private var connectionId: Long = ConsentIntents.MISSING_CONNECTION_ID
    private var decisionSubmitted: Boolean = false
    private var observedConnection: InboundConnection? = null
    private var stateJob: Job? = null

    private var entryState by mutableStateOf<ConsentRegistry.Entry?>(null)
    private var inboundState by mutableStateOf<InboundConnectionState?>(null)
    private var accepted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        bindIntent(intent)

        setContent {
            MagicKitTheme {
                ConsentSheetContent(
                    entry = entryState,
                    accepted = accepted,
                    inboundState = inboundState,
                    onAccept = { submitDecision(true) },
                    onReject = { submitDecision(false) },
                    onCancelReceiving = {
                        observedConnection?.cancel()
                        finish()
                    },
                    onOpenUri = ::openReceivedUri,
                    onCopyText = ::copyReceivedText,
                    onClose = ::finish,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        bindIntent(intent)
    }

    override fun onDestroy() {
        stateJob?.cancel()
        if (connectionId != ConsentIntents.MISSING_CONNECTION_ID) {
            ConsentModalRegistry.instance.unregister(connectionId)
        }
        super.onDestroy()
    }

    private fun bindIntent(intent: Intent?) {
        val id = intent?.getLongExtra(ConsentIntents.EXTRA_CONNECTION_ID, ConsentIntents.MISSING_CONNECTION_ID)
            ?: ConsentIntents.MISSING_CONNECTION_ID
        if (id == ConsentIntents.MISSING_CONNECTION_ID) {
            finish()
            return
        }
        val entry = ConsentRegistry.instance.lookup(id)
        if (entry == null) {
            finish()
            return
        }
        connectionId = id
        entryState = entry
        ConsentModalRegistry.instance.register(id) {
            runOnUiThread { finish() }
        }
    }

    private fun submitDecision(isAccepted: Boolean) {
        val entry = entryState ?: return
        if (decisionSubmitted) return
        decisionSubmitted = true
        ConsentModalRegistry.instance.unregister(connectionId)

        if (isAccepted) {
            observedConnection = entry.connection
            accepted = true
        }

        val action = if (isAccepted) ConsentIntents.ACTION_ACCEPT else ConsentIntents.ACTION_REJECT
        sendBroadcast(
            Intent(action).apply {
                setPackage(packageName)
                putExtra(ConsentIntents.EXTRA_CONNECTION_ID, connectionId)
            },
        )

        if (isAccepted) {
            stateJob?.cancel()
            stateJob = lifecycleScope.launch {
                entry.connection.state.collect { st ->
                    inboundState = st
                }
            }
        } else {
            finish()
        }
    }

    private fun openReceivedUri(uriString: String, mimeType: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(viewIntent) }
            .onFailure {
                Toast.makeText(this, "Không tìm thấy ứng dụng để mở tệp này", Toast.LENGTH_SHORT).show()
            }
    }

    private fun copyReceivedText(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Quick Share", text))
        Toast.makeText(this, "Đã sao chép vào bộ nhớ tạm", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ConsentSheetContent(
    entry: ConsentRegistry.Entry?,
    accepted: Boolean,
    inboundState: InboundConnectionState?,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onCancelReceiving: () -> Unit,
    onOpenUri: (String, String) -> Unit,
    onCopyText: (String) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceBright,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (entry == null) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Yêu cầu chia sẻ đã hết hạn.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onClose) { Text("Đóng") }
                }
                return@Surface
            }

            val senderName = entry.sourceDeviceName?.takeIf { it.isNotBlank() } ?: "Thiết bị lân cận"
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!accepted) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = "$senderName muốn chia sẻ",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${entry.itemCount} mục · ${QuickShareSenderController.formatBytes(entry.totalSize)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (entry.items.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            entry.items.take(3).forEach { item ->
                                val line = when (item) {
                                    is TransferItem.File -> "${item.name} (${QuickShareSenderController.formatBytes(item.size)})"
                                    is TransferItem.Text -> item.title.ifBlank { "Văn bản" }
                                }
                                Text(
                                    text = "• $line",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (entry.items.size > 3) {
                                Text(
                                    text = "...và ${entry.items.size - 3} mục khác",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "MÃ PIN",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = entry.pin,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f)) {
                            Text("Từ chối")
                        }
                        Button(onClick = onAccept, modifier = Modifier.weight(1f)) {
                            Text("Chấp nhận")
                        }
                    }
                } else {
                    when (val st = inboundState) {
                        is InboundConnectionState.Receiving -> {
                            val progress = st.progress
                            val fraction = progress.fraction.toFloat()
                            Text(
                                text = "Đang nhận từ $senderName",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "${(fraction * 100).toInt()}% (${QuickShareSenderController.formatBytes(progress.bytesTransferred)} / ${QuickShareSenderController.formatBytes(progress.totalSize)})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = onCancelReceiving, modifier = Modifier.fillMaxWidth()) {
                                Text("Hủy nhận")
                            }
                        }

                        is InboundConnectionState.Completed -> {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                text = "Đã nhận xong từ $senderName!",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val fileCount = st.items.count { it is ReceivedItem.File }
                            if (fileCount > 0) {
                                Text(
                                    text = "Đã lưu $fileCount tệp vào thư mục nhận.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val firstText = st.items.filterIsInstance<ReceivedItem.Text>().firstOrNull()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (firstText != null) {
                                    val textBody = firstText.data.toString(Charsets.UTF_8)
                                    OutlinedButton(
                                        onClick = { onCopyText(textBody) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("Sao chép")
                                    }
                                }
                                Button(onClick = onClose, modifier = Modifier.weight(1f)) {
                                    Text("Xong")
                                }
                            }
                        }

                        is InboundConnectionState.Failed -> {
                            Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(44.dp))
                            Text("Nhận thất bại: ${st.reason}", style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Đóng") }
                        }

                        is InboundConnectionState.Cancelled,
                        is InboundConnectionState.Rejected,
                        -> {
                            Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(44.dp))
                            Text("Phiên truyền đã bị hủy.", style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Đóng") }
                        }

                        else -> {
                            Text("Đang chuẩn bị nhận từ $senderName...", style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            OutlinedButton(onClick = onCancelReceiving, modifier = Modifier.fillMaxWidth()) {
                                Text("Hủy")
                            }
                        }
                    }
                }
            }
        }
    }
}
