package labs.hongducdev.magickit.core.quickshare

import android.annotation.SuppressLint
import android.content.Context
import dev.bluehouse.bada.discovery.NearbyPeer
import dev.bluehouse.bada.discovery.NearbyPeerDiscovery
import dev.bluehouse.bada.discovery.NearbyPeerEvent
import dev.bluehouse.bada.discovery.NearbyPeerRoute
import dev.bluehouse.bada.discovery.UserFacingMediumFeatures
import dev.bluehouse.bada.discovery.ble.BleAdvertiseHandle
import dev.bluehouse.bada.discovery.ble.BleAdvertiser
import dev.bluehouse.bada.discovery.bootstrap.BleGattInitialControlClient
import dev.bluehouse.bada.discovery.bootstrap.BleGattInitialControlServer
import dev.bluehouse.bada.discovery.bootstrap.BleL2capInitialControlClient
import dev.bluehouse.bada.discovery.bootstrap.BluetoothClassicBootstrapClient
import dev.bluehouse.bada.discovery.diagnostics.DiagnosticLog
import dev.bluehouse.bada.discovery.medium.MediumRegistries
import dev.bluehouse.bada.discovery.wifi.AndroidWifiCapabilities
import dev.bluehouse.bada.protocol.connection.FileSource
import dev.bluehouse.bada.protocol.connection.OutboundConnection
import dev.bluehouse.bada.protocol.connection.OutboundConnectionState
import dev.bluehouse.bada.protocol.connection.OutboundResult
import dev.bluehouse.bada.protocol.connection.TextSource
import dev.bluehouse.bada.protocol.endpoint.DeviceType
import dev.bluehouse.bada.protocol.endpoint.EndpointInfo
import dev.bluehouse.bada.protocol.medium.Medium
import dev.bluehouse.bada.service.receiver.AdvertisedDeviceNames
import dev.bluehouse.bada.service.receiver.OutboundSessionActiveHolder
import dev.bluehouse.bada.service.receiver.ReceiverAdvertisementStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom

data class QuickShareSendUiState(
    val payloadTitle: String = "",
    val payloadSubtitle: String = "",
    val deviceName: String = "",
    val peers: List<NearbyPeer> = emptyList(),
    val selectedPeerName: String? = null,
    val routeSubtitle: String? = null,
    val connectionState: OutboundConnectionState = OutboundConnectionState.Idle,
    val activeMedium: Medium? = null,
    val terminalError: String? = null,
    val isDiscovering: Boolean = false,
)

/**
 * Coroutine-driven Quick Share sender controller built directly on Bada's
 * `:core-protocol`, `:discovery-android`, and `:service-android`.
 */
class QuickShareSenderController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val files: List<FileSource>,
    private val texts: List<TextSource>,
) {
    private val appContext = context.applicationContext
    private val senderEndpointId: String = OutboundConnection.generateEndpointId()
    private val senderName: String = AdvertisedDeviceNames.resolve(appContext)
    private val senderEndpointInfo: EndpointInfo = EndpointInfo(
        version = 1,
        hidden = false,
        deviceType = DeviceType.PHONE,
        reserved = false,
        metadata = ByteArray(EndpointInfo.METADATA_LEN).also { SecureRandom().nextBytes(it) },
        deviceName = senderName,
    )
    private val senderEndpointInfoBytes: ByteArray = senderEndpointInfo.serialize()

    private val peerMap = LinkedHashMap<String, NearbyPeer>()
    private val _uiState = MutableStateFlow(
        QuickShareSendUiState(
            payloadTitle = buildPayloadTitle(files, texts),
            payloadSubtitle = buildPayloadSubtitle(files, texts),
            deviceName = senderName,
        ),
    )
    val uiState: StateFlow<QuickShareSendUiState> = _uiState.asStateFlow()

    private var discoveryJob: Job? = null
    private var transferJob: Job? = null
    private var activeConnection: OutboundConnection? = null
    private var bleAdvertiseHandle: BleAdvertiseHandle? = null
    private var senderGattServer: BleGattInitialControlServer? = null
    private var btBootstrapClient: BluetoothClassicBootstrapClient? = null
    private var l2capBootstrapClient: BleL2capInitialControlClient? = null
    private var gattBootstrapClient: BleGattInitialControlClient? = null

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        OutboundSessionActiveHolder.setOutboundSessionActive(true)
        startSenderGattServer()

        discoveryJob?.cancel()
        discoveryJob = scope.launch {
            _uiState.update { it.copy(isDiscovering = true, terminalError = null) }
            ReceiverAdvertisementStateHolder.awaitNotAdvertising()
            startBlePulse()
            val discovery = NearbyPeerDiscovery(appContext)
            discovery.browse().collect { event ->
                when (event) {
                    is NearbyPeerEvent.Resolved -> {
                        peerMap[event.peer.stableId] = event.peer
                        _uiState.update { it.copy(peers = peerMap.values.toList()) }
                    }
                    is NearbyPeerEvent.Lost -> {
                        peerMap.remove(event.stableId)
                        _uiState.update { it.copy(peers = peerMap.values.toList()) }
                    }
                }
            }
        }
    }

    fun selectPeer(peer: NearbyPeer) {
        if (transferJob?.isActive == true) return
        val plan = SendBootstrapPlan.resolve(peer)
        if (!plan.isConnectable) {
            _uiState.update {
                it.copy(terminalError = plan.failureReason ?: "Không tìm thấy tuyến kết nối khả dụng")
            }
            return
        }

        // Pause peer-list browsing while keeping BLE pulse alive until secure channel is up.
        discoveryJob?.cancel()
        discoveryJob = null

        _uiState.update {
            it.copy(
                isDiscovering = false,
                selectedPeerName = peer.displayName(),
                routeSubtitle = plan.subtitle,
                connectionState = OutboundConnectionState.Connecting,
                terminalError = null,
            )
        }

        transferJob = scope.launch {
            val routes = SendBootstrapPlan.viableRoutes(peer)
            if (routes.isEmpty()) {
                _uiState.update {
                    it.copy(
                        connectionState = OutboundConnectionState.Failed("Không có tuyến kết nối khả dụng"),
                        terminalError = "Không có tuyến kết nối khả dụng",
                    )
                }
                return@launch
            }

            for ((index, route) in routes.withIndex()) {
                val attemptPlan = SendBootstrapPlan.forRoute(peer, route)
                val isLastAttempt = index == routes.lastIndex
                _uiState.update {
                    it.copy(
                        routeSubtitle = attemptPlan.subtitle,
                        connectionState = OutboundConnectionState.Connecting,
                    )
                }

                val outcome = attemptRouteWithReresolve(peer, route, attemptPlan)
                val shouldFallback = !isLastAttempt &&
                    outcome is OutboundResult.Failed &&
                    SendBootstrapRetryPolicy.isRetryableBootstrapFailure(outcome.reason)
                if (shouldFallback) continue

                if (outcome is OutboundResult.Failed) {
                    _uiState.update {
                        it.copy(
                            connectionState = OutboundConnectionState.Failed(outcome.reason),
                            terminalError = outcome.reason,
                        )
                    }
                }
                return@launch
            }
        }
    }

    fun cancelTransfer() {
        activeConnection?.cancel()
        btBootstrapClient?.cancelPendingConnect()
        l2capBootstrapClient?.cancelPendingConnect()
        gattBootstrapClient?.cancelPendingConnect()
        transferJob?.cancel()
        transferJob = null
        _uiState.update {
            it.copy(
                connectionState = OutboundConnectionState.Cancelled(
                    dev.bluehouse.bada.protocol.connection.CancelCause.LOCAL,
                ),
            )
        }
    }

    fun retryDiscovery() {
        cancelTransfer()
        _uiState.update {
            it.copy(
                selectedPeerName = null,
                routeSubtitle = null,
                connectionState = OutboundConnectionState.Idle,
                terminalError = null,
            )
        }
        startDiscovery()
    }

    fun close() {
        activeConnection?.cancel()
        btBootstrapClient?.cancelPendingConnect()
        l2capBootstrapClient?.cancelPendingConnect()
        gattBootstrapClient?.cancelPendingConnect()
        transferJob?.cancel()
        discoveryJob?.cancel()
        bleAdvertiseHandle?.close()
        bleAdvertiseHandle = null
        senderGattServer?.stop()
        senderGattServer = null
        OutboundSessionActiveHolder.setOutboundSessionActive(false)
    }

    private suspend fun attemptRouteWithReresolve(
        peer: NearbyPeer,
        route: NearbyPeerRoute,
        attemptPlan: SendBootstrapPlan,
    ): OutboundResult {
        val first = runSingleAttempt(attemptPlan)
        if (first !is OutboundResult.Failed) return first
        if (!LanReresolvePolicy.shouldReresolveLan(route, first.reason)) return first

        val freshLan = reresolveLan(peer, LanReresolvePolicy.DEFAULT_TIMEOUT_MILLIS) ?: return first
        val retryPlan = SendBootstrapPlan.forRoute(peer, freshLan)
        _uiState.update { it.copy(routeSubtitle = retryPlan.subtitle) }
        return runSingleAttempt(retryPlan)
    }

    private suspend fun reresolveLan(peer: NearbyPeer, timeoutMs: Long): NearbyPeerRoute.Lan? {
        val discovery = NearbyPeerDiscovery(appContext)
        val match = withTimeoutOrNull(timeoutMs) {
            discovery.browse().firstOrNull { event ->
                event is NearbyPeerEvent.Resolved &&
                    matchesPeer(event.peer, peer) &&
                    SendBootstrapPlan.viableRoutes(event.peer).any { it is NearbyPeerRoute.Lan }
            } as? NearbyPeerEvent.Resolved
        }
        return match?.peer?.let {
            SendBootstrapPlan.viableRoutes(it).filterIsInstance<NearbyPeerRoute.Lan>().firstOrNull()
        }
    }

    private fun matchesPeer(candidate: NearbyPeer, target: NearbyPeer): Boolean {
        val targetId = target.endpointId
        return if (targetId != null && candidate.endpointId != null) {
            candidate.endpointId == targetId
        } else {
            candidate.stableId == target.stableId
        }
    }

    private suspend fun runSingleAttempt(plan: SendBootstrapPlan): OutboundResult {
        val route = (plan.action as? SendBootstrapPlan.Action.Direct)?.route
            ?: return OutboundResult.Failed(plan.failureReason ?: "Không có tuyến kết nối khả dụng")
        val connection = buildConnection(route)
            ?: return OutboundResult.Failed("Initial connect failed: không thể mở tuyến ${plan.subtitle}")

        activeConnection = connection
        val collector = scope.launch {
            connection.state.combine(connection.activeMedium) { st, med -> st to med }.collect { (st, med) ->
                if (st is OutboundConnectionState.AwaitingRemoteAcceptance ||
                    st is OutboundConnectionState.Sending ||
                    st == OutboundConnectionState.Completed
                ) {
                    stopBlePulse()
                }
                _uiState.update {
                    it.copy(
                        connectionState = st,
                        activeMedium = med,
                    )
                }
            }
        }
        return try {
            val outcome = connection.run(files, texts)
            // Ensure final state is reflected even if collector was cancelled before observing it.
            _uiState.update {
                it.copy(
                    connectionState = connection.state.value,
                    activeMedium = connection.activeMedium.value,
                )
            }
            outcome
        } finally {
            collector.cancel()
            activeConnection = null
            btBootstrapClient = null
            l2capBootstrapClient = null
            gattBootstrapClient = null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun buildConnection(route: NearbyPeerRoute): OutboundConnection? {
        val mediumRegistry = MediumRegistries.defaultForContext(appContext)
        val wifiCapabilities = AndroidWifiCapabilities.read(appContext)
        return when (route) {
            is NearbyPeerRoute.Lan -> OutboundConnection(
                targetAddress = route.address,
                port = route.port,
                endpointId = senderEndpointId,
                endpointInfo = senderEndpointInfoBytes,
                mediumRegistry = mediumRegistry,
                logger = { line -> DiagnosticLog.e(TAG, line) },
                wifiCapabilities = wifiCapabilities,
            )
            is NearbyPeerRoute.BluetoothClassic -> {
                if (!UserFacingMediumFeatures.BLUETOOTH_CLASSIC_BOOTSTRAP_ROUTE_ENABLED &&
                    !UserFacingMediumFeatures.BLUETOOTH_CLASSIC_USER_FACING_ENABLED
                ) {
                    return null
                }
                val client = BluetoothClassicBootstrapClient(appContext)
                btBootstrapClient = client
                val transport = try {
                    client.connect(route.macAddress)
                } finally {
                    btBootstrapClient = null
                } ?: return null
                OutboundConnection(
                    transport = transport,
                    endpointId = senderEndpointId,
                    endpointInfo = senderEndpointInfoBytes,
                    mediumRegistry = mediumRegistry,
                    logger = { line -> DiagnosticLog.e(TAG, line) },
                    wifiCapabilities = wifiCapabilities,
                )
            }
            is NearbyPeerRoute.BleL2cap -> {
                val client = BleL2capInitialControlClient(appContext)
                l2capBootstrapClient = client
                val transport = try {
                    client.connect(route.macAddress, route.psm)
                } finally {
                    l2capBootstrapClient = null
                } ?: return null
                OutboundConnection(
                    transport = transport,
                    endpointId = senderEndpointId,
                    endpointInfo = senderEndpointInfoBytes,
                    mediumRegistry = mediumRegistry,
                    logger = { line -> DiagnosticLog.e(TAG, line) },
                    wifiCapabilities = wifiCapabilities,
                )
            }
            is NearbyPeerRoute.BleGatt -> {
                val client = BleGattInitialControlClient(appContext)
                gattBootstrapClient = client
                val transport = try {
                    client.connect(route.macAddress)
                } finally {
                    gattBootstrapClient = null
                } ?: return null
                OutboundConnection(
                    transport = transport,
                    endpointId = senderEndpointId,
                    endpointInfo = senderEndpointInfoBytes,
                    mediumRegistry = mediumRegistry,
                    logger = { line -> DiagnosticLog.e(TAG, line) },
                    wifiCapabilities = wifiCapabilities,
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBlePulse() {
        runCatching {
            val advertiser = BleAdvertiser(appContext, senderEndpointId)
            bleAdvertiseHandle = advertiser.start()
        }
    }

    private fun stopBlePulse() {
        bleAdvertiseHandle?.close()
        bleAdvertiseHandle = null
    }

    @SuppressLint("MissingPermission")
    private fun startSenderGattServer() {
        runCatching {
            val server = BleGattInitialControlServer(
                context = appContext,
                endpointIdProvider = { senderEndpointId.toByteArray(Charsets.US_ASCII) },
            )
            if (server.start(senderEndpointInfo) { transport -> runCatching { transport.close() } }) {
                senderGattServer = server
            }
        }
    }

    companion object {
        private const val TAG = "MagicKitQuickShare"

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format("%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format("%.1f MB", mb)
            return String.format("%.2f GB", mb / 1024.0)
        }

        private fun buildPayloadTitle(files: List<FileSource>, texts: List<TextSource>): String = when {
            files.size == 1 -> files.first().name
            files.size > 1 -> "${files.size} tệp"
            texts.isNotEmpty() -> texts.first().title.ifBlank { "Văn bản / Liên kết" }
            else -> "Không có dữ liệu"
        }

        private fun buildPayloadSubtitle(files: List<FileSource>, texts: List<TextSource>): String = when {
            files.isNotEmpty() -> formatBytes(files.sumOf { it.size })
            texts.isNotEmpty() -> texts.first().text.take(80)
            else -> ""
        }
    }
}
