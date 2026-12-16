package org.bakasu.bakasu.data.companion

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.bakasu.bakasu.domain.model.BridgeException
import org.bakasu.bakasu.domain.model.BridgeFailure

internal interface BridgeSocket : Closeable {
    val peerAddress: String
    val peerName: String
    val isConnected: Boolean
    val inputStream: InputStream
    val outputStream: OutputStream
    fun connect()
}

internal class BluetoothBridgeSocket(val socket: BluetoothSocket) : BridgeSocket {
    override val peerAddress: String = socket.remoteDevice.address.uppercase(Locale.ROOT)
    override val peerName: String
        get() = try {
            socket.remoteDevice.name.orEmpty().ifBlank { peerAddress }
        } catch (error: SecurityException) {
            throw BridgeException(BridgeFailure.PERMISSION, error)
        }
    override val isConnected: Boolean get() = socket.isConnected
    override val inputStream: InputStream get() = socket.inputStream
    override val outputStream: OutputStream get() = socket.outputStream
    override fun connect() = try {
        socket.connect()
    } catch (error: SecurityException) {
        throw BridgeException(BridgeFailure.PERMISSION, error)
    }
    override fun close() = socket.close()
}

internal class TcpBridgeSocket(
    private val socket: Socket,
    override val peerAddress: String,
    private val remoteEndpoint: InetSocketAddress? = null,
    private val localAddress: InetAddress? = null,
) : BridgeSocket {
    override val peerName: String get() = peerAddress
    override val isConnected: Boolean get() = socket.isConnected && !socket.isClosed
    override val inputStream: InputStream get() = socket.getInputStream()
    override val outputStream: OutputStream get() = socket.getOutputStream()

    override fun connect() {
        val target = remoteEndpoint ?: return
        socket.tcpNoDelay = true
        if (localAddress != null && !socket.isBound) {
            socket.bind(InetSocketAddress(localAddress, 0))
        }
        socket.connect(target, 3_000)
    }

    override fun close() = socket.close()
}

internal data class WifiDirectGroup(val ssid: String, val passphrase: String, val groupOwnerHost: String)

internal data class WifiDirectEndpoint(
    val peerAddress: String,
    val host: String,
    val mainPort: Int,
    val spawnPort: Int,
    val localAddress: InetAddress?,
)

internal class BridgeWifiDirect(private val application: Application) {
    companion object {
        private const val TAG = "BridgeWifiDirect"
    }

    private val manager: WifiP2pManager? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@lazy null
        if (!application.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) return@lazy null
        application.getSystemService(WifiP2pManager::class.java)
    }

    @Volatile
    private var channel: WifiP2pManager.Channel? = null

    fun isAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (manager == null) return false
        return hasPermission()
    }

    private fun hasPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return ContextCompat.checkSelfPermission(application, permission) == PackageManager.PERMISSION_GRANTED
    }

    @Synchronized
    private fun ensureChannel(): Pair<WifiP2pManager, WifiP2pManager.Channel>? {
        val p2p = manager ?: return null
        val active = channel ?: p2p.initialize(application, Looper.getMainLooper()) { channel = null }?.also { channel = it }
        return active?.let { p2p to it }
    }

    suspend fun startGroupOwner(): WifiDirectGroup? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (!hasPermission()) return null
        val (p2p, ch) = ensureChannel() ?: return null
        existingGroupOwner(p2p, ch)?.let { return it }
        return withTimeoutOrNull(6.seconds) { createAndAwaitGroupOwner(p2p, ch) }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun createAndAwaitGroupOwner(p2p: WifiP2pManager, ch: WifiP2pManager.Channel): WifiDirectGroup? {
        val changed = CompletableDeferred<Unit>()
        val receiver = connectionReceiver { changed.complete(Unit) }
        registerReceiver(receiver)
        return try {
            val created = createGroupCall(p2p, ch)
            if (!created) return existingGroupOwner(p2p, ch)
            repeat(25) {
                existingGroupOwner(p2p, ch)?.let { return it }
                withTimeoutOrNull(200.milliseconds) { changed.await() }
                delay(200.milliseconds)
            }
            existingGroupOwner(p2p, ch)
        } finally {
            runCatching { application.unregisterReceiver(receiver) }
        }
    }

    suspend fun joinGroup(ssid: String, passphrase: String, groupOwnerHost: String): InetAddress? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (!hasPermission()) return null
        val (p2p, ch) = ensureChannel() ?: return null
        existingClientAddress(p2p, ch, ssid, groupOwnerHost)?.let { return it }
        return withTimeoutOrNull(8.seconds) { connectAndAwaitClient(p2p, ch, ssid, passphrase, groupOwnerHost) }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun connectAndAwaitClient(
        p2p: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        ssid: String,
        passphrase: String,
        groupOwnerHost: String,
    ): InetAddress? {
        val changed = CompletableDeferred<Unit>()
        val receiver = connectionReceiver { changed.complete(Unit) }
        registerReceiver(receiver)
        return try {
            val config = WifiP2pConfig.Builder().setNetworkName(ssid).setPassphrase(passphrase).build()
            if (!connectCall(p2p, ch, config)) return null
            repeat(35) {
                existingClientAddress(p2p, ch, ssid, groupOwnerHost)?.let { return it }
                withTimeoutOrNull(200.milliseconds) { changed.await() }
                delay(200.milliseconds)
            }
            existingClientAddress(p2p, ch, ssid, groupOwnerHost)
        } finally {
            runCatching { application.unregisterReceiver(receiver) }
        }
    }

    fun stopGroup() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val (p2p, ch) = ensureChannel() ?: return
        runCatching {
            p2p.cancelConnect(ch, null)
            p2p.removeGroup(ch, null)
        }.onFailure { Log.w(TAG, "Wi-Fi Direct cleanup failed", it) }
    }

    fun findLocalP2pAddress(peerHost: String): InetAddress? {
        val peerBytes = runCatching { InetAddress.getByName(peerHost).address }.getOrNull() ?: return null
        if (peerBytes.size != 4) return null
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback) continue
            for (addr in iface.inetAddresses.toList()) {
                if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                val bytes = addr.address
                if (bytes[0] == peerBytes[0] && bytes[1] == peerBytes[1] && bytes[2] == peerBytes[2]) return addr
            }
        }
        return null
    }

    private suspend fun existingGroupOwner(p2p: WifiP2pManager, ch: WifiP2pManager.Channel): WifiDirectGroup? {
        val group = requestGroupInfo(p2p, ch) ?: return null
        if (!group.isGroupOwner) return null
        val ssid = group.networkName?.takeIf { it.isNotBlank() } ?: return null
        val passphrase = group.passphrase?.takeIf { it.isNotBlank() } ?: return null
        val host = requestConnectionInfo(p2p, ch)?.groupOwnerAddress?.hostAddress ?: return null
        return WifiDirectGroup(ssid, passphrase, host)
    }

    private suspend fun existingClientAddress(
        p2p: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        ssid: String,
        groupOwnerHost: String,
    ): InetAddress? {
        val info = requestConnectionInfo(p2p, ch) ?: return null
        if (!info.groupFormed) return null
        val group = requestGroupInfo(p2p, ch)
        if (group != null && group.networkName != ssid) return null
        val host = info.groupOwnerAddress?.hostAddress ?: groupOwnerHost
        return findLocalP2pAddress(host)
    }

    private suspend fun createGroupCall(p2p: WifiP2pManager, ch: WifiP2pManager.Channel): Boolean {
        if (!hasPermission()) return false
        return suspendCancellableCoroutine { cont ->
            try {
                p2p.createGroup(ch, actionListener { cont.resume(it) })
            } catch (error: SecurityException) {
                Log.w(TAG, "Wi-Fi Direct createGroup permission denied", error)
                cont.resume(false)
            }
        }
    }

    private suspend fun connectCall(p2p: WifiP2pManager, ch: WifiP2pManager.Channel, config: WifiP2pConfig): Boolean {
        if (!hasPermission()) return false
        return suspendCancellableCoroutine { cont ->
            try {
                p2p.connect(ch, config, actionListener { cont.resume(it) })
            } catch (error: SecurityException) {
                Log.w(TAG, "Wi-Fi Direct connect permission denied", error)
                cont.resume(false)
            }
        }
    }

    private suspend fun requestGroupInfo(p2p: WifiP2pManager, ch: WifiP2pManager.Channel): WifiP2pGroup? {
        if (!hasPermission()) return null
        return suspendCancellableCoroutine { cont ->
            try {
                p2p.requestGroupInfo(ch) { group -> if (cont.isActive) cont.resume(group) }
            } catch (error: SecurityException) {
                Log.w(TAG, "Wi-Fi Direct requestGroupInfo permission denied", error)
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private suspend fun requestConnectionInfo(p2p: WifiP2pManager, ch: WifiP2pManager.Channel): WifiP2pInfo? = suspendCancellableCoroutine { cont ->
        p2p.requestConnectionInfo(ch) { info -> if (cont.isActive) cont.resume(info) }
    }

    private fun actionListener(onResult: (Boolean) -> Unit) = object : WifiP2pManager.ActionListener {
        override fun onSuccess() = onResult(true)
        override fun onFailure(reason: Int) {
            Log.w(TAG, "Wi-Fi Direct action failed: $reason")
            onResult(false)
        }
    }

    private fun connectionReceiver(onChange: () -> Unit) = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) onChange()
        }
    }

    private fun registerReceiver(receiver: BroadcastReceiver) {
        val filter = IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        ContextCompat.registerReceiver(application, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
