package org.bakasu.bakasu.data.companion

import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Semaphore
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import okio.BufferedSource
import org.bakasu.bakasu.data.webui.WebUiBackend
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.model.WebUiCommandResult
import org.bakasu.bakasu.domain.model.WebUiProcess

internal class WebUiSession(
    val token: String,
    val moduleId: String,
    val moduleName: String,
    val phonePeer: String,
    val offeredAt: Long,
) {
    var claimed = false
}

internal object WearWebUiSession {
    @get:Synchronized
    @set:Synchronized
    var current: WebUiSession? = null

    val isActive: Boolean get() = current != null

    @Synchronized
    fun end(token: String, peerAddress: String? = null, onlyUnclaimed: Boolean = false) {
        val session = current ?: return
        if (onlyUnclaimed && session.claimed) return
        if (session.token == token && (peerAddress == null || session.phonePeer.equals(peerAddress, true))) current = null
    }
}

class RemoteWebUiBackend internal constructor(
    private val transport: CompanionBridgeRepository,
    private val peerAddress: String,
    private val token: String,
    val moduleId: String,
    val moduleName: String,
) : WebUiBackend {
    companion object {
        suspend fun claim(transport: CompanionBridgeRepository, peerAddress: String): RemoteWebUiBackend? {
            for (attempt in 0 until 3) {
                val result = runCatching {
                    val connection = transport.connect(peerAddress, BridgeOperation.CLAIM)
                    val session = connection.use { CompanionBridgeRepository.handshake(it.socket) { it.input.expect<BridgeMessage.Session>() } }
                    val module = session.module
                    require(module.isNotEmpty() && '/' !in module && module != "..") { "Invalid module" }
                    RemoteWebUiBackend(transport, peerAddress, session.token, module, session.name.ifEmpty { module })
                }
                val backend = result.getOrNull()
                if (backend != null) return backend
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                Log.w("RemoteWebUi", "Session claim failed (attempt ${attempt + 1})", error)
                if (attempt < 2) delay(250.milliseconds)
            }
            return null
        }
    }

    private val requests = Semaphore(1, true)
    private val processes = Semaphore(1, true)
    private val connections = mutableSetOf<BridgeConnection>()
    private val fileStreams = mutableMapOf<BridgeConnection, RemoteFileInputStream>()
    private var closed = false

    private fun connect(operation: BridgeOperation): BridgeConnection {
        synchronized(connections) { check(!closed) }
        val connection = transport.connect(peerAddress, operation)
        val accepted = synchronized(connections) { !closed && connections.add(connection) }
        if (accepted) return connection
        connection.close()
        error("Remote WebUI is closed")
    }

    private fun releaseConnection(connection: BridgeConnection?, lane: Semaphore) {
        try {
            if (connection == null) return
            synchronized(connections) { connections.remove(connection) }
            connection.close()
        } finally {
            lane.release()
        }
    }

    private fun <T> call(
        request: BridgeMessage.Request,
        onConnection: ((BridgeConnection) -> Unit)? = null,
        read: (BufferedSource) -> T,
    ): T {
        val streaming = request is BridgeMessage.Spawn
        val lane = if (streaming) processes else requests
        lane.acquire()
        var connection: BridgeConnection? = null
        try {
            val active = connect(if (streaming) BridgeOperation.SPAWN else BridgeOperation.RPC)
            connection = active
            onConnection?.invoke(active)
            active.output.writeMessage(request)
            if (streaming || request is BridgeMessage.Exec) return read(active.input)
            return CompanionBridgeRepository.handshake(active.socket) { read(active.input) }
        } catch (error: Exception) {
            Log.w("RemoteWebUi", "Module RPC failed", error)
            throw error
        } finally {
            releaseConnection(connection, lane)
        }
    }

    private fun items(request: BridgeMessage.Request): String = call(request) { input ->
        val response = input.readMessage() as? BridgeMessage.Items
        response?.items?.toString() ?: "[]"
    }

    override fun execute(command: String): WebUiCommandResult = runCatching {
        call(BridgeMessage.Exec(token, command)) { (it.readMessage() as? BridgeMessage.Exit)?.result }
    }.getOrNull() ?: WebUiCommandResult(-1, "", "")

    override fun spawn(command: String): WebUiProcess = RemoteWebUiProcess { onConnection, read ->
        call(BridgeMessage.Spawn(token, command), onConnection, read)
    }

    override fun listModules(): String = runCatching { items(BridgeMessage.Modules(token)) }.getOrNull() ?: "[]"

    override fun openFile(path: String): InputStream? {
        var connection: BridgeConnection? = null
        var acquired = false
        var streaming = false
        try {
            requests.acquire()
            acquired = true
            val active = connect(BridgeOperation.RPC)
            connection = active
            active.output.writeMessage(BridgeMessage.FileRequest(token, path))
            val stream = receiveFile(active) ?: return ByteArray(0).inputStream()
            streaming = true
            val registered = synchronized(connections) { !closed && fileStreams.put(active, stream) == null }
            if (!registered) stream.close()
            return stream
        } catch (_: Exception) {
            return null
        } finally {
            if (acquired && !streaming) releaseConnection(connection, requests)
        }
    }

    private fun receiveFile(connection: BridgeConnection): RemoteFileInputStream? {
        fun next() = CompanionBridgeRepository.handshake(connection.socket) {
            val header = connection.input.readControl()
            if (header == BridgeMessage.FileEnd) return@handshake ByteArray(0)
            if (header !is BridgeMessage.Chunk) throw IOException("Unexpected file message")
            connection.input.readByteArray(header.size.toLong())
        }
        fun acknowledge() {
            connection.output.writeMessage(BridgeMessage.Ack)
        }
        val initial = next()
        if (initial.isEmpty()) {
            acknowledge()
            return null
        }
        return RemoteFileInputStream(initial, ::next, ::acknowledge) {
            synchronized(connections) { fileStreams.remove(connection) }
            releaseConnection(connection, requests)
        }
    }

    override fun listPackages(type: String): String = runCatching { items(BridgeMessage.Packages(token, type)) }.getOrNull() ?: "[]"

    override fun getPackagesInfo(packageNamesJson: String): String = runCatching {
        items(BridgeMessage.PackagesInfo(token, Json.decodeFromString<List<String>>(packageNamesJson)))
    }.getOrNull() ?: "[]"

    override fun iconPng(packageName: String, size: Int): ByteArray? = runCatching {
        call(BridgeMessage.Icon(token, packageName, size)) { input ->
            val header = input.readControl() as? BridgeMessage.IconData
            header?.let { input.readByteArray(it.size.toLong()) }
        }
    }.getOrNull()

    fun close(notifyPeer: Boolean = true) {
        val (active, files) = synchronized(connections) {
            if (closed) return
            closed = true
            val snapshot = connections.toList() to fileStreams.values.toList()
            connections.clear()
            fileStreams.clear()
            snapshot
        }
        files.forEach { it.close() }
        active.forEach { it.close() }
        if (!notifyPeer) return
        transport.applicationScope.launch(Dispatchers.IO) {
            val connection = runCatching { transport.connect(peerAddress, BridgeOperation.CLOSED) }
            val result = connection.mapCatching { it.use { socket -> socket.output.writeMessage(BridgeMessage.Close(token)) } }
            result.onFailure { Log.w("CompanionBridge", "Session close failed", it) }
            transport.clearWifiDirect()
        }
    }
}

internal class RemoteFileInputStream(
    initial: ByteArray,
    private val next: () -> ByteArray,
    private val acknowledge: () -> Unit,
    private val onClosed: () -> Unit,
) : InputStream() {
    private var chunk = initial
    private var offset = 0

    @Volatile
    private var closed = false

    override fun read(): Int {
        if (!ensure()) return -1
        return chunk[offset++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!ensure()) return -1
        val count = minOf(len, chunk.size - offset)
        System.arraycopy(chunk, offset, b, off, count)
        offset += count
        return count
    }

    override fun available(): Int = if (closed) 0 else chunk.size - offset

    private fun ensure(): Boolean {
        if (closed) return false
        if (offset < chunk.size) return true
        try {
            if (chunk.isNotEmpty()) chunk = next()
            offset = 0
            if (closed) return false
            if (chunk.isNotEmpty()) return true
            acknowledge()
            close()
            return false
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        onClosed()
    }
}

internal suspend fun serveWebUiCall(
    connection: BridgeConnection,
    backend: WebUiBackend,
    spawnOnly: Boolean = false,
    ensurePackages: suspend () -> Unit,
) {
    try {
        val input = connection.input
        val output = connection.output
        val request = input.readMessage() as? BridgeMessage.Request ?: throw IOException("Expected a WebUI request")
        val moduleId = synchronized(WearWebUiSession) {
            WearWebUiSession.current?.takeIf { it.claimed && it.token == request.token && it.phonePeer.equals(connection.peer, true) }?.moduleId
        }
        if (moduleId == null || spawnOnly != (request is BridgeMessage.Spawn)) {
            output.writeMessage(BridgeMessage.Error(BridgeFailure.CONNECTION))
            return
        }
        dispatchWebUiRequest(connection, request, moduleId, backend, ensurePackages)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Log.w("RemoteWebUi", "Module RPC failed")
    } finally {
        connection.close()
    }
}

private suspend fun dispatchWebUiRequest(
    connection: BridgeConnection,
    request: BridgeMessage.Request,
    moduleId: String,
    backend: WebUiBackend,
    ensurePackages: suspend () -> Unit,
) {
    val output = connection.output
    fun sendItems(json: String) {
        output.writeMessage(BridgeMessage.Items(Json.parseToJsonElement(json).jsonArray))
    }
    when (request) {
        is BridgeMessage.Exec -> output.writeMessage(BridgeMessage.Exit(backend.execute(request.command)))

        is BridgeMessage.Modules -> sendItems(backend.listModules())

        is BridgeMessage.Packages -> {
            ensurePackages()
            sendItems(backend.listPackages(request.filter))
        }

        is BridgeMessage.PackagesInfo -> {
            ensurePackages()
            sendItems(backend.getPackagesInfo(Json.encodeToString(request.names)))
        }

        is BridgeMessage.Icon -> {
            val png = backend.iconPng(request.packageName, request.size)
            if (png == null) {
                output.writeMessage(BridgeMessage.Error(BridgeFailure.CONNECTION))
            } else {
                output.writeMessage(BridgeMessage.IconData(png.size), png)
            }
        }

        is BridgeMessage.FileRequest -> serveWebUiFile(connection, request, moduleId, backend)

        is BridgeMessage.Spawn -> serveWebUiProcess(connection) { backend.spawn(request.command) }
    }
}

private fun serveWebUiFile(connection: BridgeConnection, request: BridgeMessage.FileRequest, moduleId: String, backend: WebUiBackend) {
    val webRoot = File("/data/adb/modules/$moduleId/webroot")
    val file = File(request.path).normalize()
    val stream = if (file.path.startsWith(webRoot.path + "/")) backend.openFile(file.path) else null
    if (stream == null) {
        connection.output.writeMessage(BridgeMessage.Error(BridgeFailure.CONNECTION))
        return
    }
    stream.use { source ->
        val buffer = ByteArray(CHUNK_SIZE)
        while (true) {
            val count = source.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            connection.output.writeMessage(BridgeMessage.Chunk(count), if (count == buffer.size) buffer else buffer.copyOf(count))
        }
        connection.output.writeMessage(BridgeMessage.FileEnd)
    }
    CompanionBridgeRepository.handshake(connection.socket) { connection.input.expect<BridgeMessage.Ack>() }
}
