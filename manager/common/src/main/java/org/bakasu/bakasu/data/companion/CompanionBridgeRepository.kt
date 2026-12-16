package org.bakasu.bakasu.data.companion

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.io.Closeable
import java.lang.ref.WeakReference
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okio.BufferedSink
import okio.BufferedSource
import okio.buffer
import okio.sink
import okio.source
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.data.settings.CompanionBridgeConfig
import org.bakasu.bakasu.domain.model.BridgeAction
import org.bakasu.bakasu.domain.model.BridgeComparison
import org.bakasu.bakasu.domain.model.BridgeException
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.model.BridgePeer
import org.bakasu.bakasu.domain.model.BridgeRequest
import org.bakasu.bakasu.domain.model.BridgeStage
import org.bakasu.bakasu.domain.model.BridgeState
import org.bakasu.bakasu.domain.model.BridgeTransfer
import org.bakasu.bakasu.domain.model.ManagerDevice

private val deadlines = Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "webui-bt-handshake").apply { isDaemon = true } }

private fun BridgeSocket.closeSafely() {
    runCatching { close() }.onFailure { Log.w("CompanionBridge", "Connection close failed", it) }
}

private fun <T> handshakeMillis(socket: BridgeSocket, timeoutMillis: Long, block: () -> T): T {
    val deadline = deadlines.schedule({ socket.closeSafely() }, timeoutMillis, TimeUnit.MILLISECONDS)
    return try {
        block()
    } finally {
        deadline.cancel(false)
    }
}

private class OutgoingHandoff(val action: BridgeAction, val value: String, val title: String) {
    var reachedPhone = false
    var sessionToken: String? = null
}

private class ForegroundActivityTracker : Application.ActivityLifecycleCallbacks {
    @Volatile private var resumed: WeakReference<Activity>? = null
    val current: Activity? get() = resumed?.get()?.takeUnless { it.isFinishing }

    override fun onActivityResumed(activity: Activity) {
        resumed = WeakReference(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        if (resumed?.get() === activity) resumed = null
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

private data class BridgePhoneCandidate(val peer: BridgePeer, val phone: Boolean?, val connected: Boolean?)

internal class BridgeConnection(val socket: BridgeSocket, private val onClosed: (BridgeConnection) -> Unit) : Closeable {
    val peer: String = socket.peerAddress
    private val rawInput by lazy { socket.inputStream.source().buffer() }
    private val rawOutput by lazy { socket.outputStream.sink().buffer() }
    private var secureInput: BufferedSource? = null
    private var secureOutput: BufferedSink? = null
    val input: BufferedSource get() = secureInput ?: rawInput
    val output: BufferedSink get() = secureOutput ?: rawOutput
    lateinit var channel: BridgeChannel
        private set
    private var closed = false

    fun initiate(operation: BridgeOperation) {
        val exchange = BridgeKeyExchange()
        output.writeMessage(BridgeMessage.Hello(BRIDGE_VERSION, operation, exchange.commitment(exchange.publicKey)))
        val challenge = input.expect<BridgeMessage.Challenge>()
        output.writeMessage(BridgeMessage.KeyShare(exchange.publicKey))
        secure(exchange, operation, challenge.publicKey, client = true)
    }

    fun accept(hello: BridgeMessage.Hello) {
        val exchange = BridgeKeyExchange()
        output.writeMessage(BridgeMessage.Challenge(exchange.publicKey))
        val share = input.expect<BridgeMessage.KeyShare>()
        check(constantTimeEquals(exchange.commitment(share.publicKey), hello.commitment))
        secure(exchange, hello.operation, share.publicKey, client = false)
    }

    private fun secure(exchange: BridgeKeyExchange, operation: BridgeOperation, peerKey: String, client: Boolean) {
        channel = exchange.agree(operation, peerKey, client, input, output)
        secureInput = channel.input
        secureOutput = channel.output
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        try {
            socket.closeSafely()
        } finally {
            onClosed(this)
        }
    }
}

internal suspend fun <T> BridgeSocket.runCancellable(block: suspend () -> T): T = coroutineScope {
    suspendCancellableCoroutine { continuation ->
        val worker = launch(Dispatchers.IO) {
            val result = runCatching { block() }
            if (continuation.isActive) continuation.resumeWith(result)
        }
        continuation.invokeOnCancellation {
            closeSafely()
            worker.cancel()
        }
    }
}

private fun BridgeConnection.readApproval(): BridgeMessage {
    val message = input.readControl()
    if (message !is BridgeMessage.Error) return message
    when (message.reason) {
        BridgeFailure.REJECTED, BridgeFailure.NOTIFICATIONS -> throw BridgeException(message.reason)
        else -> throw BridgeException(BridgeFailure.CONNECTION)
    }
}

private suspend fun awaitApproval(
    connection: BridgeConnection,
    operation: String,
    previousKey: String?,
    transfer: MutableStateFlow<BridgeTransfer?>,
): String = withTimeoutOrNull(CONFIRMATION_TIMEOUT) {
    val channel = connection.channel
    val initial = CompanionBridgeRepository.handshake(connection.socket, 10) { connection.readApproval() }
    val requiresConfirmation = initial is BridgeMessage.Waiting && initial.requiresConfirmation
    check(requiresConfirmation || previousKey != null)
    if (requiresConfirmation) {
        val comparison = BridgeComparison(UUID.randomUUID().toString(), channel.comparisonCode(operation))
        transfer.value = BridgeTransfer(BridgeStage.WAITING, comparison = comparison)
        launch {
            val answer = transfer.mapNotNull { it?.comparison }.first { it.id == comparison.id && it.approved != null }
            val accepted = answer.approved == true
            val reply = if (accepted) BridgeMessage.Confirmed else BridgeMessage.Error(BridgeFailure.REJECTED)
            val sent = runCatching { connection.output.writeMessage(reply) }
            if (!accepted) throw BridgeException(BridgeFailure.REJECTED)
            sent.getOrThrow()
        }
    } else if (initial is BridgeMessage.Waiting) {
        transfer.value = BridgeTransfer(BridgeStage.WAITING)
        connection.output.writeMessage(BridgeMessage.Ack)
    }
    val response = if (initial is BridgeMessage.Waiting) connection.socket.runCancellable { connection.readApproval() } else initial
    val approved = response as? BridgeMessage.Approved ?: throw BridgeException(BridgeFailure.CONNECTION)

    check(!requiresConfirmation || transfer.value?.comparison?.approved == true)
    if (previousKey != null && constantTimeEquals(approved.proof, channel.proof(previousKey, "server", operation))) {
        return@withTimeoutOrNull previousKey
    }
    check(requiresConfirmation && constantTimeEquals(approved.proof, channel.proof(channel.pairingSecret, "server", operation)))

    channel.pairingSecret
} ?: throw BridgeException(BridgeFailure.CONNECTION)

class CompanionBridgeRepository(
    private val application: Application,
    private val preferences: AppSettingsRepository,
    internal val applicationScope: CoroutineScope,
    device: ManagerDevice,
) {
    companion object {
        // RFCOMM service UUIDs for the main and spawn channels.
        // Decode the first two groups as ASCII to reveal the project's name.
        // 8ace-babe is a nod to Java's CAFEBABE magic number, and 20251219 marks the project's birthday.
        internal val SERVICE_UUID: UUID = UUID.fromString("42616b61-5355-8ace-babe-202512190001")
        internal val SPAWN_UUID: UUID = UUID.fromString("42616b61-5355-8ace-babe-202512190002")

        internal fun <T> handshake(socket: BridgeSocket, timeoutSeconds: Long = 15, block: () -> T): T = handshakeMillis(socket, timeoutSeconds * 1000L, block)
    }

    val isWatch = device == ManagerDevice.WEAR
    internal val wifiDirect = BridgeWifiDirect(application)

    @Volatile
    internal var wifiDirectEndpoint: WifiDirectEndpoint? = null

    @Volatile
    internal var wifiDirectTcpServerOpener: ((InetAddress) -> Pair<Int, Int>?)? = null
    private val companionManager = if (!isWatch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        application.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)
    ) {
        application.getSystemService(CompanionDeviceManager::class.java)
    } else {
        null
    }

    private val activeConnections = ConcurrentHashMap.newKeySet<BridgeConnection>()
    private val serviceChannel = Semaphore(1, true)
    private var listeningOwner: Any? = null
    private val mutableState = MutableStateFlow(read())
    val state = mutableState.asStateFlow()
    private val mutableListening = MutableStateFlow(false)
    val listening = mutableListening.asStateFlow()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    internal fun associationId(address: String): Int? = companionManager?.myAssociations
        ?.firstOrNull { it.deviceMacAddress?.toString().equals(address, true) }?.id

    @Suppress("DEPRECATION")
    private fun CompanionDeviceManager.legacyAssociationAddress(address: String): String? = associations.firstOrNull { it.equals(address, ignoreCase = true) }

    private fun read(): BridgeState {
        val config = preferences.bridge.value
        val address = config.address
        val associated = when {
            companionManager == null || address == null -> false
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> associationId(address) != null
            else -> companionManager.legacyAssociationAddress(address) != null
        }
        return BridgeState(
            peer = address?.let { BridgePeer(it, config.name.orEmpty().ifBlank { it }) },
            enabled = config.enabled == true,
            connected = activeConnections.isNotEmpty(),
            remembered = config.remembered,
            nearbyDevicesGranted = hasBluetoothPermission(),
            notificationsGranted = application.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            associationSupported = companionManager != null,
            associated = associated,
        )
    }

    fun refresh() {
        synchronized(activeConnections) {
            mutableState.value = read()
        }
    }

    internal fun connection(socket: BridgeSocket, onRelease: () -> Unit = {}): BridgeConnection = BridgeConnection(socket) {
        try {
            synchronized(activeConnections) {
                activeConnections.remove(it)
                mutableState.update { state -> state.copy(connected = activeConnections.isNotEmpty()) }
            }
        } finally {
            onRelease()
        }
    }

    internal fun markConnected(connection: BridgeConnection) {
        synchronized(activeConnections) {
            activeConnections.add(connection)
            mutableState.update { it.copy(connected = true) }
        }
    }

    private fun hasBluetoothPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(application, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    internal fun adapter(): BluetoothAdapter {
        val adapter = application.getSystemService(BluetoothManager::class.java)?.adapter ?: throw BridgeException(BridgeFailure.UNSUPPORTED)
        if (!hasBluetoothPermission()) throw BridgeException(BridgeFailure.PERMISSION)
        if (!adapter.isEnabled) throw BridgeException(BridgeFailure.BLUETOOTH_DISABLED)
        return adapter
    }

    private fun bondedDevices(): Set<BluetoothDevice> = try {
        adapter().bondedDevices
    } catch (error: SecurityException) {
        throw BridgeException(BridgeFailure.PERMISSION, error)
    }

    private fun phoneCandidate(device: BluetoothDevice): BridgePhoneCandidate = try {
        val phone = when (device.bluetoothClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.PHONE -> true
            null, 0, BluetoothClass.Device.Major.UNCATEGORIZED -> null
            else -> false
        }
        val connected = if (activeConnections.any { it.peer.equals(device.address, true) && it.socket.isConnected }) {
            true
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.BAKLAVA_1) {
            null
        } else {
            try {
                device.isConnected(BluetoothDevice.TRANSPORT_BREDR) || device.isConnected(BluetoothDevice.TRANSPORT_LE)
            } catch (error: SecurityException) {
                throw error
            } catch (error: RuntimeException) {
                Log.w("CompanionBridge", "Phone connection state unavailable", error)
                null
            }
        }
        BridgePhoneCandidate(BridgePeer(device.address, device.name.orEmpty().ifBlank { device.address }), phone, connected)
    } catch (error: SecurityException) {
        throw BridgeException(BridgeFailure.PERMISSION, error)
    }

    fun setRemembered(remembered: Boolean) {
        preferences.bridge.update { it.copy(remembered = remembered) }
        refresh()
    }

    internal fun savePeer(peer: BridgePeer, secret: String, remember: Boolean = false) {
        if (!state.value.peer?.address.equals(peer.address, true)) closeConnections()
        preferences.bridge.update {
            it.copy(address = peer.address.uppercase(Locale.ROOT), name = peer.name, secret = secret, remembered = remember)
        }
        refresh()
    }

    fun observePresence(address: String) {
        if (isWatch || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val manager = companionManager ?: throw BridgeException(BridgeFailure.ASSOCIATION)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
                @Suppress("DEPRECATION")
                return manager.startObservingDevicePresence(address)
            }
            val id = associationId(address) ?: throw BridgeException(BridgeFailure.ASSOCIATION_FAILED)
            manager.startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(id).build())
        } catch (error: Exception) {
            throw BridgeException(BridgeFailure.ASSOCIATION_FAILED, error)
        } finally {
            refresh()
        }
    }

    val needsReceiverSetup get() = preferences.bridge.value.enabled == null

    fun setEnabled(enabled: Boolean) {
        if (enabled) adapter()
        preferences.bridge.update { it.copy(enabled = enabled) }
        refresh()
        if (enabled) startServer() else stopServer()
    }

    fun disconnect() {
        val peer = state.value.peer
        stopServer()
        clearWifiDirect()
        if (isWatch) WearWebUiSession.current = null
        val manager = companionManager
        if (manager != null && peer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.myAssociations.filter { it.deviceMacAddress?.toString().equals(peer.address, true) }.forEach { manager.disassociate(it.id) }
        } else if (manager != null && peer != null) {
            manager.legacyAssociationAddress(peer.address)?.let {
                @Suppress("DEPRECATION")
                manager.disassociate(it)
            }
        }
        preferences.bridge.update { CompanionBridgeConfig(enabled = false) }
        refresh()
    }

    internal fun startServer() {
        adapter()
        ContextCompat.startForegroundService(application, Intent(application, CompanionBridgeService::class.java))
    }

    @Synchronized
    internal fun setListening(owner: Any, value: Boolean) {
        if (value) {
            listeningOwner = owner
            mutableListening.value = true
        } else if (listeningOwner === owner) {
            listeningOwner = null
            mutableListening.value = false
        }
    }

    internal fun stopServer() {
        closeConnections()
        application.stopService(Intent(application, CompanionBridgeService::class.java))
    }

    internal fun closeConnections() {
        activeConnections.forEach(BridgeConnection::close)
    }

    internal fun clearWifiDirect() {
        wifiDirectEndpoint = null
        wifiDirect.stopGroup()
    }

    private val transferMutex = Mutex()
    private var outgoingJob: Job? = null
    private val mutablePermissionRequest = MutableStateFlow<String?>(null)
    val permissionRequest = mutablePermissionRequest.asStateFlow()
    private var permissionAnswer: CompletableDeferred<Boolean>? = null
    private val mutableTransfer = MutableStateFlow<BridgeTransfer?>(null)
    val transfer = mutableTransfer.asStateFlow()
    private val mutableRequest = MutableStateFlow<BridgeRequest?>(null)
    val incomingRequest = mutableRequest.asStateFlow()

    @get:Synchronized
    @set:Synchronized
    internal var pendingRequest: PendingBridgeRequest? = null
        set(value) {
            check(value == null || field == null) { "A phone request is already pending" }
            field = value
            mutableRequest.value = value?.request
        }

    private val activityTracker = if (isWatch) null else ForegroundActivityTracker().also(application::registerActivityLifecycleCallbacks)
    internal val foregroundActivity: Activity? get() = activityTracker?.current

    fun answerPermission(id: String, granted: Boolean) {
        if (mutablePermissionRequest.value == id) {
            mutablePermissionRequest.value = null
            permissionAnswer?.complete(granted)
        }
    }

    fun answerComparison(id: String, approved: Boolean) {
        mutableTransfer.update { transfer ->
            val comparison = transfer?.comparison ?: return@update transfer
            if (comparison.id != id || comparison.approved != null) return@update transfer
            transfer.copy(comparison = comparison.copy(approved = approved))
        }
    }

    fun dismissTransfer() {
        mutableTransfer.value = null
    }

    fun cancelTransfer() {
        outgoingJob?.cancel()
        mutablePermissionRequest.value = null
        permissionAnswer?.cancel()
        permissionAnswer = null
        mutableTransfer.value = null
    }

    @Synchronized
    fun presentRequest(id: String) {
        pendingRequest?.takeIf { it.request.id == id }?.presented?.complete(Unit)
    }

    @Synchronized
    fun approveRequest(id: String, remember: Boolean?) {
        val pending = pendingRequest?.takeIf { it.request.id == id } ?: return
        if (remember != null) {
            pending.approval.complete(remember)
            return
        }
        synchronized(pending) {
            pending.rejection.complete(Unit)
            pending.expire()
        }
    }

    @Synchronized
    fun launchRequest(id: String, open: (BridgeRequest) -> Boolean) {
        val request = mutableRequest.value?.takeIf { it.id == id && it.readyToOpen } ?: return
        val pending = pendingRequest?.takeIf { it.request.id == id } ?: return
        synchronized(pending) {
            if (!pending.expired && !pending.opened.isCompleted) pending.opened.complete(open(request))
        }
    }

    @Synchronized
    internal fun readyRequest(id: String) {
        mutableRequest.value?.takeIf { it.id == id }?.let { mutableRequest.value = it.copy(readyToOpen = true) }
    }

    @Synchronized
    internal fun endRequest(id: String) {
        val pending = pendingRequest?.takeIf { it.request.id == id } ?: return
        pending.expire()
        pending.approval.cancel()
        pending.opened.cancel()
        pendingRequest = null
    }

    internal fun savedSecret(address: String): String? = preferences.bridge.value.takeIf { it.address.equals(address, true) }?.secret

    private suspend fun requestBluetoothPermission() {
        if (hasBluetoothPermission()) return
        val answer = CompletableDeferred<Boolean>()
        permissionAnswer = answer
        mutablePermissionRequest.value = UUID.randomUUID().toString()
        try {
            if (!answer.await()) throw BridgeException(BridgeFailure.PERMISSION)
        } finally {
            permissionAnswer = null
            mutablePermissionRequest.value = null
        }
    }

    suspend fun handoff(action: BridgeAction, value: String = "", title: String = "", reportFailure: Boolean = true): Unit = transferMutex.withLock {
        outgoingJob = currentCoroutineContext().job
        val request = OutgoingHandoff(action, value, title)
        try {
            mutableTransfer.value = null
            requestBluetoothPermission()
            require(isValidHandoff(action, value))
            sendToPhone(request)
        } catch (error: CancellationException) {
            mutableTransfer.value = null
            request.sessionToken?.let { WearWebUiSession.end(it) }
            if (request.sessionToken != null) stopServer()
            throw error
        } catch (error: Exception) {
            val failure = (error as? BridgeException)?.reason ?: BridgeFailure.CONNECTION
            request.sessionToken?.let { WearWebUiSession.end(it, onlyUnclaimed = failure == BridgeFailure.RESULT_UNKNOWN) }
            if (request.sessionToken != null && !WearWebUiSession.isActive) stopServer()
            mutableTransfer.value = if (reportFailure) BridgeTransfer(BridgeStage.FAILED, failure) else null
            throw BridgeException(failure, error)
        } finally {
            outgoingJob = null
        }
    }

    private suspend fun sendToPhone(request: OutgoingHandoff) {
        val devices = bondedDevices().map(::phoneCandidate)
        val remembered = state.value.peer?.address
        val phones = devices.filter { it.peer.address.equals(remembered, true) || it.phone != false }
        if (phones.isEmpty()) throw BridgeException(BridgeFailure.NOT_PAIRED)
        val candidates = phones.filter { it.connected != false }.sortedBy { !it.peer.address.equals(remembered, true) }
        if (candidates.isEmpty()) throw BridgeException(BridgeFailure.NOT_CONNECTED)
        val probeDeadline = SystemClock.elapsedRealtime() + 5_000L
        for ((peer, _, connected) in candidates) {
            val remainingMillis = probeDeadline - SystemClock.elapsedRealtime()
            if (remainingMillis <= 0L) break
            mutableTransfer.value = BridgeTransfer(if (connected == true) BridgeStage.CONNECTING else BridgeStage.CHECKING)
            if (tryHandoff(peer, request, remainingMillis)) return
        }
        throw BridgeException(BridgeFailure.CONNECTION)
    }

    private suspend fun tryHandoff(peer: BridgePeer, request: OutgoingHandoff, remainingMillis: Long): Boolean = try {
        val socket = createSocket(peer.address, SERVICE_UUID)
        socket.runCancellable { connection(socket).use { sendHandoff(it, peer, request, remainingMillis) } }
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (request.reachedPhone || error is BridgeException && error.reason == BridgeFailure.PERMISSION) throw error
        false
    }

    private suspend fun sendHandoff(connection: BridgeConnection, peer: BridgePeer, request: OutgoingHandoff, remainingMillis: Long) {
        handshakeMillis(connection.socket, remainingMillis) {
            connection.socket.connectBridge()
            connection.initiate(BridgeOperation.HANDOFF)
        }
        request.reachedPhone = true
        mutableTransfer.value = BridgeTransfer(BridgeStage.CONNECTING)
        val operation = handoffAuthenticationAction(request.action, request.value, request.title)
        val previousKey = savedSecret(peer.address)
        val proof = previousKey?.let { connection.channel.proof(it, "client", operation) }
        connection.output.writeMessage(BridgeMessage.Handoff(request.action, request.value, request.title, proof.orEmpty()))
        val key = awaitApproval(connection, operation, previousKey, mutableTransfer)
        handshake(connection.socket) {
            connection.output.writeMessage(BridgeMessage.Proof(connection.channel.proof(key, "client", operation)))
            connection.input.expect<BridgeMessage.Ack>()
            savePeer(peer, key)
            markConnected(connection)
        }
        mutableTransfer.value = BridgeTransfer(BridgeStage.CONNECTING)
        var readyMessage = BridgeMessage.Ready()
        if (request.action == BridgeAction.WEBUI) {
            val token = UUID.randomUUID().toString()
            WearWebUiSession.current = WebUiSession(token, request.value, request.title, peer.address, SystemClock.elapsedRealtime())
            request.sessionToken = token
            startServer()
            if (withTimeoutOrNull(10.seconds) { listening.first { it } } == null) throw BridgeException(BridgeFailure.CONNECTION)
            readyMessage = tryUpgradeWifiDirect(connection)
        }
        exchangeHandoff(
            sendReady = { connection.output.writeMessage(readyMessage) },
            readResult = { handshake(connection.socket, 30) { connection.input.readControl() } },
        )
        mutableTransfer.value = BridgeTransfer(BridgeStage.OPENED)
    }

    private suspend fun tryUpgradeWifiDirect(connection: BridgeConnection): BridgeMessage.Ready {
        if (!wifiDirect.isAvailable()) return BridgeMessage.Ready()
        return try {
            handshake(connection.socket, 10) { connection.output.writeMessage(BridgeMessage.WifiDirectUpgrade) }
            val reply = handshake(connection.socket, 10) { connection.input.readControl() }
            if (reply !is BridgeMessage.WifiDirectOffer) return BridgeMessage.Ready()
            val localAddress = wifiDirect.joinGroup(reply.ssid, reply.passphrase, reply.groupOwnerHost)
            val ports = localAddress?.let { wifiDirectTcpServerOpener?.invoke(it) }
            val host = localAddress?.hostAddress
            if (host != null && ports != null) {
                BridgeMessage.Ready(host, ports.first, ports.second)
            } else {
                wifiDirect.stopGroup()
                BridgeMessage.Ready()
            }
        } catch (error: CancellationException) {
            wifiDirect.stopGroup()
            throw error
        } catch (error: Exception) {
            Log.w("CompanionBridge", "Wi-Fi Direct upgrade failed, falling back to Bluetooth", error)
            wifiDirect.stopGroup()
            BridgeMessage.Ready()
        }
    }

    private fun createSocket(address: String, uuid: UUID): BridgeSocket = try {
        BluetoothBridgeSocket(adapter().getRemoteDevice(address).createRfcommSocketToServiceRecord(uuid))
    } catch (error: SecurityException) {
        throw BridgeException(BridgeFailure.PERMISSION, error)
    }

    private fun BridgeSocket.connectBridge() {
        try {
            connect()
        } catch (error: SecurityException) {
            throw BridgeException(BridgeFailure.PERMISSION, error)
        }
    }

    internal fun connect(address: String, operation: BridgeOperation): BridgeConnection {
        val key = savedSecret(address) ?: throw BridgeException(BridgeFailure.SETUP_REQUIRED)
        connectWifiDirect(address, operation, key)?.let { return it }
        val serialize = operation != BridgeOperation.SPAWN
        if (serialize) serviceChannel.acquire()
        var connection: BridgeConnection? = null
        try {
            val socket = createSocket(address, if (serialize) SERVICE_UUID else SPAWN_UUID)
            val active = connection(socket) { if (serialize) serviceChannel.release() }
            connection = active
            return handshake(socket) { authenticatePeer(active, operation, key) }
        } catch (error: Exception) {
            if (connection != null) {
                connection.close()
            } else if (serialize) {
                serviceChannel.release()
            }
            if (error is BridgeException) throw error
            throw BridgeException(BridgeFailure.CONNECTION, error)
        }
    }

    private fun connectWifiDirect(address: String, operation: BridgeOperation, key: String): BridgeConnection? {
        val endpoint = wifiDirectEndpoint?.takeIf { it.peerAddress.equals(address, true) } ?: return null
        val port = if (operation == BridgeOperation.SPAWN) endpoint.spawnPort else endpoint.mainPort
        val socket = TcpBridgeSocket(Socket(), endpoint.peerAddress, InetSocketAddress(endpoint.host, port), endpoint.localAddress)
        val active = connection(socket)
        return try {
            handshake(socket, 5) { authenticatePeer(active, operation, key) }
        } catch (error: Exception) {
            active.close()
            wifiDirectEndpoint = null
            Log.w("CompanionBridge", "Wi-Fi Direct TCP connect failed, falling back to Bluetooth", error)
            null
        }
    }

    private fun authenticatePeer(connection: BridgeConnection, operation: BridgeOperation, key: String): BridgeConnection {
        connection.socket.connectBridge()
        connection.initiate(operation)
        val response = connection.input.expect<BridgeMessage.Proof>()
        val expected = connection.channel.proof(key, "server", operation.name)
        check(constantTimeEquals(response.proof, expected))
        connection.output.writeMessage(BridgeMessage.Proof(connection.channel.proof(key, "client", operation.name)))
        connection.input.expect<BridgeMessage.Ack>()
        markConnected(connection)
        return connection
    }

    internal fun authenticate(connection: BridgeConnection): BridgeOperation = handshake(connection.socket) {
        val peer = connection.socket.peerAddress
        val hello = connection.input.expect<BridgeMessage.Hello>()
        check(hello.version == BRIDGE_VERSION) { "Unsupported bridge protocol version" }
        val operation = hello.operation
        if (operation == BridgeOperation.HANDOFF) {
            check(!isWatch && state.value.enabled)
            check(bondedDevices().any { it.address.equals(peer, true) })
            connection.accept(hello)
            return@handshake operation
        }
        check(isWatch && state.value.peer?.address.equals(peer, true))
        val key = savedSecret(peer)
        check(!key.isNullOrEmpty())
        connection.accept(hello)
        val proof = connection.channel.proof(key, "server", operation.name)
        connection.output.writeMessage(BridgeMessage.Proof(proof))
        val response = connection.input.expect<BridgeMessage.Proof>()
        check(constantTimeEquals(response.proof, connection.channel.proof(key, "client", operation.name)))
        connection.output.writeMessage(BridgeMessage.Ack)
        markConnected(connection)
        operation
    }
}
