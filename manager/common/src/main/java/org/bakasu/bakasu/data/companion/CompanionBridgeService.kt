package org.bakasu.bakasu.data.companion

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothServerSocket
import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.packageinfo.InstalledPackageRepository
import org.bakasu.bakasu.data.webui.LocalWebUiBackend
import org.bakasu.bakasu.domain.model.BridgeAction
import org.bakasu.bakasu.domain.model.BridgeException
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.model.BridgePeer
import org.bakasu.bakasu.domain.model.BridgeRequest
import org.bakasu.bakasu.domain.usecase.RefreshInstalledModulesUseCase
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject

fun interface BridgeIntents {
    fun ongoing(context: Context): Intent
    fun request(context: Context, requestId: String): Intent? = null
}

object BridgeActivityLaunch {
    const val PEER = "bridge_peer"
    const val REQUEST = "bridge_request"
    val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    fun ready(request: String?) {
        request?.let { pending[it]?.complete(true) }
    }
    fun failed(request: String?) {
        request?.let { pending[it]?.complete(false) }
    }
}

private suspend fun approveHandoff(
    connection: BridgeConnection,
    pending: PendingBridgeRequest,
    operation: String,
    key: String,
): Boolean? = coroutineScope {
    val requiresConfirmation = pending.request.requiresConfirmation
    CompanionBridgeRepository.handshake(connection.socket) {
        connection.output.writeMessage(BridgeMessage.Waiting(requiresConfirmation))
    }
    val watchConfirmed = CompletableDeferred<Unit>()
    val proof = async {
        connection.socket.runCancellable {
            val response = connection.input.readControl()
            if (response is BridgeMessage.Error) throw BridgeException(BridgeFailure.REJECTED)
            val expected = if (requiresConfirmation) BridgeMessage.Confirmed else BridgeMessage.Ack
            if (response != expected) throw BridgeException(BridgeFailure.CONNECTION)
            watchConfirmed.complete(Unit)
            connection.input.expect<BridgeMessage.Proof>()
        }
    }
    val approvals = async {
        watchConfirmed.await()
        pending.approval.await()
    }
    val remember = withTimeoutOrNull(CONFIRMATION_TIMEOUT) {
        select {
            pending.rejection.onAwait { null }
            approvals.onAwait { it }
        }
    }
    val reply = when {
        pending.rejection.isCompleted -> BridgeMessage.Error(BridgeFailure.REJECTED)
        remember == null -> BridgeMessage.Error(BridgeFailure.CONNECTION)
        else -> BridgeMessage.Approved(connection.channel.proof(key, "server", operation))
    }
    check(!proof.isCompleted)
    CompanionBridgeRepository.handshake(connection.socket) { connection.output.writeMessage(reply) }
    if (reply is BridgeMessage.Error) {
        approvals.cancel()
        proof.cancel()
        return@coroutineScope null
    }
    val response = withTimeout(15.seconds) { proof.await() }
    check(constantTimeEquals(response.proof, connection.channel.proof(key, "client", operation)))
    remember
}

class CompanionBridgeService : Service() {
    private companion object {
        const val TAG = "CompanionBridge"
        const val CHANNEL = "wear_webui_bridge"
        const val ONGOING_ID = 47001
        const val OPEN_ID = 47002
    }

    private val repository: CompanionBridgeRepository by inject()
    private val bridgeIntents: BridgeIntents by inject()
    private val packageRepository: InstalledPackageRepository by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sockets = ConcurrentHashMap.newKeySet<BridgeSocket>()
    private val servers = ConcurrentHashMap.newKeySet<BluetoothServerSocket>()
    private val tcpServers = ConcurrentHashMap.newKeySet<ServerSocket>()
    private var listener: Job? = null

    @Volatile
    private var socketsReady = false

    @Volatile
    private var latestStartId = 0
    private val notifications get() = getSystemService(NotificationManager::class.java)

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.wear_bridge), NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val enabled = if (repository.isWatch) WearWebUiSession.isActive else repository.state.value.enabled
        if (!enabled) {
            repository.setListening(this, false)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            repository.adapter()
            startBridgeForeground()
            if (repository.isWatch) repository.wifiDirectTcpServerOpener = ::openWifiDirectServers
            if (listener?.isActive != true) {
                listener = scope.launch { listen() }
            } else if (socketsReady) {
                repository.setListening(this, true)
            }
        } catch (error: Exception) {
            Log.w(TAG, "Bluetooth listener unavailable", error)
            repository.setListening(this, false)
            stopSelf(startId)
        }
        return if (repository.isWatch) START_NOT_STICKY else START_STICKY
    }

    private fun startBridgeForeground() {
        val content = PendingIntent.getActivity(this, ONGOING_ID, bridgeIntents.ongoing(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(getString(R.string.wear_bridge))
            .setContentText(getString(R.string.wear_bridge_receiving))
            .setContentIntent(content)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(ONGOING_ID, notification)
        }
    }

    private fun openServer(uuid: UUID): BluetoothServerSocket {
        val server = try {
            repository.adapter().listenUsingRfcommWithServiceRecord(getString(R.string.wear_bridge), uuid)
        } catch (error: SecurityException) {
            repository.refresh()
            throw BridgeException(BridgeFailure.PERMISSION, error)
        }
        servers.add(server)
        return server
    }

    private suspend fun listen(): Unit = try {
        coroutineScope {
            val main = openServer(CompanionBridgeRepository.SERVICE_UUID)
            val spawn = if (repository.isWatch) openServer(CompanionBridgeRepository.SPAWN_UUID) else null
            socketsReady = true
            repository.setListening(this@CompanionBridgeService, true)
            launch { acceptConnections(main, streaming = false) }
            if (spawn != null) launch { acceptConnections(spawn, streaming = true) }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Log.w(TAG, "Bluetooth listener stopped", error)
        Unit
    } finally {
        socketsReady = false
        repository.setListening(this, false)
        stopSelf()
    }

    private fun CoroutineScope.acceptConnections(server: BluetoothServerSocket, streaming: Boolean) = try {
        while (isActive) {
            val socket = BluetoothBridgeSocket(server.accept())
            sockets.add(socket)
            launch { serve(socket, streaming) }
        }
    } finally {
        stopSelf()
    }

    private fun openWifiDirectServers(bindAddress: InetAddress): Pair<Int, Int>? = try {
        closeTcpServers()
        val main = ServerSocket(0, 8, bindAddress).also(tcpServers::add)
        val spawn = ServerSocket(0, 8, bindAddress).also(tcpServers::add)
        scope.launch { acceptTcpConnections(main, streaming = false) }
        scope.launch { acceptTcpConnections(spawn, streaming = true) }
        main.localPort to spawn.localPort
    } catch (error: Exception) {
        Log.w(TAG, "Wi-Fi Direct TCP listener failed", error)
        closeTcpServers()
        null
    }

    private fun CoroutineScope.acceptTcpConnections(server: ServerSocket, streaming: Boolean) {
        try {
            while (isActive) {
                val raw = server.accept()
                val peer = WearWebUiSession.current?.phonePeer
                if (peer == null) {
                    runCatching { raw.close() }
                    continue
                }
                val socket = TcpBridgeSocket(raw, peer)
                sockets.add(socket)
                launch { serve(socket, streaming) }
            }
        } catch (_: IOException) {
            // Expected when TCP servers are closed on session end or service teardown.
        }
    }

    private fun closeTcpServers() {
        tcpServers.forEach { server -> runCatching { server.close() }.onFailure { Log.w(TAG, "TCP listener close failed", it) } }
        tcpServers.clear()
    }

    private suspend fun serve(socket: BridgeSocket, streaming: Boolean) {
        try {
            repository.connection(socket).use { dispatch(it, streaming) }
        } catch (error: Exception) {
            Log.w(TAG, "Bridge WebUI connection ended", error)
        } finally {
            sockets.remove(socket)
            socket.close()
        }
    }

    private suspend fun dispatch(connection: BridgeConnection, streaming: Boolean) {
        val operation = repository.authenticate(connection)
        check((operation == BridgeOperation.SPAWN) == streaming)
        if (operation == BridgeOperation.HANDOFF) return serveHandoff(connection)
        if (operation == BridgeOperation.CLAIM) return serveClaim(connection)
        if (operation == BridgeOperation.CLOSED) {
            WearWebUiSession.end(connection.input.expect<BridgeMessage.Close>().token, connection.peer)
            get<RefreshInstalledModulesUseCase>().invoke(manual = false, checkUpdates = false)
            val shouldStop = synchronized(WearWebUiSession) {
                if (WearWebUiSession.isActive) return@synchronized false
                repository.setListening(this, false)
                true
            }
            if (shouldStop) stopSelf(latestStartId)
            return
        }
        check(operation == BridgeOperation.RPC || operation == BridgeOperation.SPAWN)
        serveWebUiCall(connection, LocalWebUiBackend(get(), packageRepository, get()), spawnOnly = streaming) {
            if (packageRepository.packages.value.isEmpty()) packageRepository.refresh()
        }
    }

    private fun serveClaim(connection: BridgeConnection) {
        val session = synchronized(WearWebUiSession) {
            val offer = WearWebUiSession.current ?: return@synchronized null
            if (offer.claimed || !offer.phonePeer.equals(connection.peer, true)) return@synchronized null
            if (SystemClock.elapsedRealtime() - offer.offeredAt !in 0 until 30_000L) return@synchronized null
            offer.claimed = true
            BridgeMessage.Session(offer.token, offer.moduleId, offer.moduleName)
        }
        try {
            connection.output.writeMessage(session ?: BridgeMessage.Error(BridgeFailure.CONNECTION))
        } catch (error: Exception) {
            Log.w("RemoteWebUi", "Session claim response failed", error)
        }
    }

    private suspend fun serveHandoff(connection: BridgeConnection) {
        val handoff = CompanionBridgeRepository.handshake(connection.socket) {
            connection.input.expect<BridgeMessage.Handoff>()
        }
        require(isValidHandoff(handoff.action, handoff.value))
        val operation = handoffAuthenticationAction(handoff.action, handoff.value, handoff.title)
        val verifiedKey = repository.savedSecret(connection.peer)?.takeIf { key ->
            val expected = connection.channel.proof(key, "client", operation)
            constantTimeEquals(handoff.proof, expected)
        }
        val key = verifiedKey ?: connection.channel.pairingSecret
        val requiresConfirmation = verifiedKey == null || !repository.state.value.remembered
        val peer = try {
            BridgePeer(connection.peer, connection.socket.peerName)
        } catch (error: SecurityException) {
            repository.refresh()
            throw BridgeException(BridgeFailure.PERMISSION, error)
        }
        val details = BridgeRequest(
            id = UUID.randomUUID().toString(),
            peer = peer,
            action = handoff.action,
            value = handoff.value,
            title = handoff.title,
            pairingCode = if (requiresConfirmation) connection.channel.comparisonCode(operation) else null,
        )
        val pending = PendingBridgeRequest(details)
        repository.pendingRequest = pending
        try {
            presentRequest(pending)
            val remember = approveHandoff(connection, pending, operation, key) ?: return
            notifications.cancel(OPEN_ID)
            completeHandoff(connection, pending, key, remember)
        } catch (error: BridgeException) {
            connection.output.writeMessage(BridgeMessage.Error(error.reason))
        } finally {
            repository.endRequest(details.id)
            notifications.cancel(OPEN_ID)
        }
    }

    private suspend fun presentRequest(pending: PendingBridgeRequest) {
        val intent = bridgeIntents.request(this, pending.request.id) ?: throw BridgeException(BridgeFailure.UNSUPPORTED)
        val dispatched = withContext(Dispatchers.Main) {
            val activity = repository.foregroundActivity ?: return@withContext false
            runCatching { activity.startActivity(intent) }.onFailure { Log.w(TAG, "Request needs a notification", it) }.isSuccess
        }
        if (dispatched && withTimeoutOrNull(1.seconds) { pending.presented.await() } != null) return

        if (!notifications.areNotificationsEnabled() || notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            throw BridgeException(BridgeFailure.NOTIFICATIONS)
        }
        val content = PendingIntent.getActivity(this, OPEN_ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(getString(R.string.wear_bridge_notification_title))
            .setContentText(getString(R.string.wear_bridge_notification))
            .setContentIntent(content)
            .setAutoCancel(true)
            .build()
        try {
            notifications.notify(OPEN_ID, notification)
        } catch (error: SecurityException) {
            throw BridgeException(BridgeFailure.NOTIFICATIONS, error)
        }
    }

    private suspend fun completeHandoff(
        connection: BridgeConnection,
        pending: PendingBridgeRequest,
        key: String,
        remember: Boolean,
    ) {
        val details = pending.request
        val next = CompanionBridgeRepository.handshake(connection.socket) {
            if (pending.rejection.isCompleted) throw BridgeException(BridgeFailure.REJECTED)
            repository.savePeer(details.peer, key, remember)
            repository.markConnected(connection)
            connection.output.writeMessage(BridgeMessage.Ack)
            connection.input.readControl()
        }
        val readyMessage = negotiateWifiDirectOnPhone(connection, details, next)
        if (readyMessage.wifiDirectHost != null && readyMessage.mainPort != null && readyMessage.spawnPort != null) {
            val localAddress = repository.wifiDirect.findLocalP2pAddress(readyMessage.wifiDirectHost)
            repository.wifiDirectEndpoint = WifiDirectEndpoint(
                details.peer.address,
                readyMessage.wifiDirectHost,
                readyMessage.mainPort,
                readyMessage.spawnPort,
                localAddress,
            )
        } else {
            repository.clearWifiDirect()
        }

        val webUi = details.action == BridgeAction.WEBUI
        val ready = if (webUi) CompletableDeferred<Boolean>() else pending.opened
        if (webUi) BridgeActivityLaunch.pending[details.id] = ready
        val opened = try {
            repository.readyRequest(details.id)
            withTimeoutOrNull(25.seconds) { ready.await() }
        } finally {
            if (webUi) BridgeActivityLaunch.pending.remove(details.id)
        }
        pending.expire()
        val launched = pending.opened.await()
        val result = opened ?: when {
            details.action == BridgeAction.LINK -> launched
            !launched -> false
            else -> null
        }
        val response = when {
            result == true -> BridgeMessage.Opened
            pending.rejection.isCompleted -> BridgeMessage.Error(BridgeFailure.REJECTED)
            result == false -> BridgeMessage.Error(BridgeFailure.OPEN_FAILED)
            else -> BridgeMessage.Error(BridgeFailure.RESULT_UNKNOWN)
        }
        connection.output.writeMessage(response)
    }

    private suspend fun negotiateWifiDirectOnPhone(
        connection: BridgeConnection,
        details: BridgeRequest,
        next: BridgeMessage,
    ): BridgeMessage.Ready {
        if (next is BridgeMessage.Ready) return next
        if (next != BridgeMessage.WifiDirectUpgrade || details.action != BridgeAction.WEBUI) {
            throw IOException("Unexpected bridge message")
        }
        val group = repository.wifiDirect.startGroupOwner()
        val offer = if (group != null) {
            BridgeMessage.WifiDirectOffer(group.ssid, group.passphrase, group.groupOwnerHost)
        } else {
            BridgeMessage.WifiDirectFallback
        }
        return CompanionBridgeRepository.handshake(connection.socket) {
            connection.output.writeMessage(offer)
            connection.input.expect<BridgeMessage.Ready>()
        }
    }

    override fun onDestroy() {
        repository.incomingRequest.value?.id?.let(repository::endRequest)
        notifications.cancel(OPEN_ID)
        socketsReady = false
        if (repository.isWatch) {
            repository.wifiDirectTcpServerOpener = null
            repository.clearWifiDirect()
        }
        repository.setListening(this, false)
        repository.closeConnections()
        closeTcpServers()
        servers.forEach { server -> runCatching { server.close() }.onFailure { Log.w(TAG, "Listener close failed", it) } }
        sockets.forEach { socket -> runCatching { socket.close() }.onFailure { Log.w(TAG, "Socket close failed", it) } }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

@RequiresApi(Build.VERSION_CODES.S)
class BridgeCompanionDeviceService : CompanionDeviceService() {
    private val repository: CompanionBridgeRepository by inject()

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (event.event != DevicePresenceEvent.EVENT_BLE_APPEARED && event.event != DevicePresenceEvent.EVENT_BT_CONNECTED) return

        startReceiverIf { repository.associationId(it) == event.associationId }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @Deprecated("Required on API 33–35. API 36 uses onDevicePresenceEvent.")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) return

        startReceiverIf { it.equals(associationInfo.deviceMacAddress?.toString(), true) }
    }

    @Deprecated("Required on API 31–32. API 33 uses AssociationInfo.")
    override fun onDeviceAppeared(address: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return

        startReceiverIf { it.equals(address, true) }
    }

    private inline fun startReceiverIf(matches: (String) -> Boolean) {
        val state = repository.state.value
        if (repository.isWatch || !state.enabled) return
        val address = state.peer?.address ?: return
        runCatching {
            if (matches(address)) repository.startServer()
        }.onFailure { Log.w("CompanionBridge", "Background receiver could not start", it) }
    }
}
