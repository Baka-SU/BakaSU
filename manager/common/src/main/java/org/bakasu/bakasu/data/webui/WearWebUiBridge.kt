package org.bakasu.bakasu.data.webui

import android.os.SystemClock
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.zip.Deflater
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipParameters
import org.bakasu.bakasu.domain.model.WebUiCommandResult
import org.bakasu.bakasu.domain.model.WebUiProcess
import org.json.JSONObject

/** Frames on an authenticated secure RFCOMM connection: type byte, 4 byte length and payload. */
object WearWebUiProtocol {
    const val CLAIM_PATH = "/resukisu/webui/claim"
    const val SPAWN_PATH = "/resukisu/webui/spawn"
    const val RPC_PATH = "/resukisu/webui/rpc"
    const val CLOSED_PATH = "/resukisu/webui/closed"

    const val FRAME_OK: Byte = 0
    const val FRAME_ERROR: Byte = 1
    const val FRAME_STDOUT: Byte = 2
    const val FRAME_STDERR: Byte = 3
    const val FRAME_EXIT: Byte = 4

    /** One part of a file read; a zero-length chunk ends the stream. */
    const val FRAME_CHUNK: Byte = 5

    /** Independent gzip member(s); only sent after the file request opts in. Empty raw chunks still terminate. */
    const val FRAME_GZIP_CHUNK: Byte = 6
    const val GZIP_CHUNK_V1 = "gzip-chunk-v1"

    /** Keeps every frame small enough for a watch heap. */
    const val CHUNK_SIZE = 64 * 1024

    fun DataOutputStream.writeFrame(type: Byte, payload: ByteArray) {
        require(payload.size <= MAX_FRAME_SIZE) { "Frame too large" }
        writeByte(type.toInt())
        writeInt(payload.size)
        write(payload)
        flush()
    }

    private const val MAX_FRAME_SIZE = 8 * 1024 * 1024

    fun DataInputStream.readFrame(): Pair<Byte, ByteArray> {
        val type = readByte()
        val size = readInt()
        require(size in 0..if (type == FRAME_CHUNK || type == FRAME_GZIP_CHUNK) CHUNK_SIZE else MAX_FRAME_SIZE) { "Invalid frame size" }
        val payload = ByteArray(size)
        readFully(payload)
        return type to payload
    }

    internal fun fileRequest(token: String, path: String): JSONObject = JSONObject()
        .put("token", token).put("op", "file").put("arg", path).put("extra", 0)
        .put("fileCodec", GZIP_CHUNK_V1)

    internal fun encodeFileChunk(raw: ByteArray, compress: Boolean, timing: FileTransferTiming): Pair<Byte, ByteArray> {
        if (!compress || raw.size < 1024) return FRAME_CHUNK to raw
        val started = System.nanoTime()
        val bytes = ByteArrayOutputStream()
        GzipCompressorOutputStream(bytes, GzipParameters().apply { compressionLevel = Deflater.BEST_SPEED }).use { it.write(raw) }
        timing.codecNanos += System.nanoTime() - started
        val gzip = bytes.toByteArray()
        return if (raw.size - gzip.size >= maxOf(64, (raw.size + 9) / 10)) FRAME_GZIP_CHUNK to gzip else FRAME_CHUNK to raw
    }

    internal fun DataOutputStream.writeFileChunks(source: InputStream, request: JSONObject, timing: FileTransferTiming) {
        val compress = request.optString("fileCodec") == GZIP_CHUNK_V1 &&
            File(request.getString("arg")).extension.lowercase(Locale.ROOT) in
            setOf("html", "htm", "css", "js", "mjs", "json", "svg", "txt", "xml", "map", "csv", "md")
        val buffer = ByteArray(CHUNK_SIZE)
        while (true) {
            val count = source.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            val (type, payload) = encodeFileChunk(buffer.copyOf(count), compress, timing)
            writeFrame(type, payload)
            timing.chunk(type, count, payload.size)
        }
        writeFrame(FRAME_CHUNK, ByteArray(0))
        timing.chunk(FRAME_CHUNK, 0, 0)
    }

    internal fun DataInputStream.readFileChunk(timing: FileTransferTiming): ByteArray {
        val (type, payload) = readFrame()
        timing.firstFrame()
        if (type == FRAME_CHUNK) {
            timing.chunk(type, payload.size, payload.size)
            return payload
        }
        if (type != FRAME_GZIP_CHUNK) throw IOException("Unexpected file frame")
        val started = System.nanoTime()
        try {
            val decoded = ByteArray(CHUNK_SIZE + 1)
            val count = GzipCompressorInputStream.builder()
                .setInputStream(payload.inputStream()).setDecompressConcatenated(true).get().use { gzip ->
                    var total = 0
                    while (total < decoded.size) {
                        val read = gzip.read(decoded, total, decoded.size - total)
                        if (read < 0) break
                        total += read
                    }
                    total
                }
            if (count !in 1..CHUNK_SIZE) throw IOException("Invalid gzip chunk output size")
            timing.chunk(type, count, payload.size)
            return decoded.copyOf(count)
        } finally {
            timing.codecNanos += System.nanoTime() - started
        }
    }

    fun WebUiCommandResult.toJson(): String = JSONObject().put("code", code).put("stdout", stdout).put("stderr", stderr).toString()

    fun commandResult(json: String): WebUiCommandResult = JSONObject(json).let {
        WebUiCommandResult(it.getInt("code"), it.optString("stdout"), it.optString("stderr"))
    }
}

/** One summary per file. Unobservable server queue/connect stages are -1, not fabricated timings. */
internal class FileTransferTiming(
    private val side: String,
    private val report: (String) -> Unit = { Log.i("RemoteWebUi", it) },
) {
    private val started = System.nanoTime()
    private var acquired = 0L
    private var connected = 0L
    private var first = 0L
    private var finished = false
    private var rawBytes = 0L
    private var wireBytes = 0L
    private var rawChunks = 0
    private var gzipChunks = 0
    var codecNanos = 0L

    fun acquired() {
        acquired = System.nanoTime()
    }
    fun connected() {
        connected = System.nanoTime()
    }
    fun firstFrame() {
        if (first == 0L) first = System.nanoTime()
    }

    fun chunk(type: Byte, raw: Int, wire: Int) {
        firstFrame()
        rawBytes += raw
        wireBytes += wire + 5L
        if (type == WearWebUiProtocol.FRAME_GZIP_CHUNK) gzipChunks++
        if (type == WearWebUiProtocol.FRAME_CHUNK && raw > 0) rawChunks++
    }

    @Synchronized
    fun finish(outcome: String) {
        if (finished) return
        finished = true
        val now = System.nanoTime()
        val queue = if (acquired == 0L) -1 else (acquired - started) / 1_000_000
        val connect = if (connected == 0L) -1 else (connected - acquired) / 1_000_000
        val firstFrame = if (first == 0L) -1 else (first - if (connected == 0L) started else connected) / 1_000_000
        val transfer = if (first == 0L) -1 else (now - first) / 1_000_000
        report(
            "file side=$side outcome=$outcome queue_ms=$queue connect_auth_ms=$connect first_frame_ms=$firstFrame " +
                "transfer_ms=$transfer total_ms=${(now - started) / 1_000_000} raw_bytes=$rawBytes wire_bytes=$wireBytes " +
                "raw_chunks=$rawChunks gzip_chunks=$gzipChunks codec_us=${codecNanos / 1000}",
        )
    }
}

/** A module offer starts after phone consent, and only that phone may claim it once. */
internal class WebUiSession(
    val token: String,
    val moduleId: String,
    val moduleName: String,
    val phonePeer: String,
    private val offeredAt: Long,
) {
    var claimed = false
        private set

    fun claim(peer: String, now: Long): Boolean {
        if (claimed || !phonePeer.equals(peer, true) || now - offeredAt !in 0 until 30_000L) return false
        claimed = true
        return true
    }
}

/** The single watch session, bound to one module and one authenticated phone. */
object WearWebUiSession {
    private var current: WebUiSession? = null

    val isActive: Boolean @Synchronized get() = current != null

    @Synchronized
    fun endCurrent() {
        current = null
    }

    /** Offers a session for [moduleId] to [phonePeer]; the returned token withdraws it. */
    @Synchronized
    fun offer(moduleId: String, moduleName: String, phonePeer: String): String = UUID.randomUUID().toString().also {
        current = WebUiSession(it, moduleId, moduleName, phonePeer, SystemClock.elapsedRealtime())
    }

    /** The pending session as JSON for the node it was offered to, at most once; otherwise null. */
    @Synchronized
    fun claim(peerAddress: String): JSONObject? {
        val session = current?.takeIf { it.claim(peerAddress, SystemClock.elapsedRealtime()) } ?: return null
        return JSONObject().put("token", session.token).put("module", session.moduleId).put("name", session.moduleName)
    }

    /** The module of the claimed session when [token] and [peerAddress] both match it, otherwise null. */
    @Synchronized
    fun moduleFor(token: String, peerAddress: String): String? = current?.takeIf { it.claimed && it.token == token && it.phonePeer.equals(peerAddress, true) }?.moduleId

    /** Ends the session of [token]; a phone may only end the session it claimed. */
    @Synchronized
    fun end(token: String, peerAddress: String? = null, onlyUnclaimed: Boolean = false) {
        val session = current ?: return
        if (onlyUnclaimed && session.claimed) return
        if (session.token == token && (peerAddress == null || session.phonePeer.equals(peerAddress, true))) current = null
    }
}

/**
 * Sends module requests from the phone to the watch at [peerAddress] over authenticated RFCOMM.
 * Blocking calls, including WebView bridge calls and file requests, must run off the main thread.
 */
class RemoteWebUiBackend internal constructor(
    private val transport: CompanionBridgeRepository,
    private val peerAddress: String,
    private val token: String,
    val moduleId: String,
    val moduleName: String,
) : WebUiBackend {
    // Each RFCOMM service has one channel per peer. Keep files serialized until consumed,
    // but let a long-lived process use its own service/channel alongside ordinary requests.
    private val requests = Semaphore(1, true)
    private val processes = Semaphore(1, true)
    private val connections = mutableSetOf<BridgeConnection>()
    private val fileStreams = mutableMapOf<BridgeConnection, RemoteFileInputStream>()
    private var closed = false

    private fun connect(operation: String): BridgeConnection {
        synchronized(connections) { check(!closed) }
        val connection = transport.connect(peerAddress, operation)
        synchronized(connections) {
            if (closed) {
                connection.close()
                error("Remote WebUI is closed")
            }
            connections.add(connection)
        }
        return connection
    }

    private fun closeConnection(connection: BridgeConnection) {
        synchronized(connections) { connections.remove(connection) }
        connection.close()
    }

    private fun <T> call(op: String, arg: String, extra: Int = 0, timeout: Boolean = true, onConnection: ((BridgeConnection) -> Unit)? = null, read: (DataInputStream) -> T): T {
        val streaming = op == "spawn"
        val lane = if (streaming) processes else requests
        lane.acquire()
        try {
            val connection = connect(if (streaming) WearWebUiProtocol.SPAWN_PATH else WearWebUiProtocol.RPC_PATH)
            try {
                onConnection?.invoke(connection)
                val output = connection.output
                val request = JSONObject().put("token", token).put("op", op).put("arg", arg).put("extra", extra)
                with(WearWebUiProtocol) { output.writeFrame(FRAME_OK, request.toString().toByteArray()) }
                val input = connection.input
                return if (timeout) CompanionBridgeRepository.handshake(connection.socket) { read(input) } else read(input)
            } finally {
                closeConnection(connection)
            }
        } catch (error: Exception) {
            Log.w("RemoteWebUi", "Module RPC failed: $op", error)
            throw error
        } finally {
            lane.release()
        }
    }

    /** A single answer frame: its payload, or null when the watch answered with an error frame. */
    private fun single(op: String, arg: String, extra: Int = 0): ByteArray? = call(op, arg, extra, timeout = op != "exec") { input ->
        val (type, payload) = with(WearWebUiProtocol) { input.readFrame() }
        if (type != WearWebUiProtocol.FRAME_OK) Log.w("RemoteWebUi", "Module RPC rejected: $op, frame=$type")
        payload.takeIf { type == WearWebUiProtocol.FRAME_OK }
    }

    override fun execute(command: String): WebUiCommandResult = runCatching {
        single("exec", command)?.let { WearWebUiProtocol.commandResult(it.decodeToString()) }
    }.getOrNull() ?: WebUiCommandResult(-1, "", "")

    override fun spawn(command: String): WebUiProcess = object : WebUiProcess {
        private val lock = Any()
        private var connection: BridgeConnection? = null
        private var closed = false

        override fun start(
            onStdout: (String) -> Unit,
            onStderr: (String) -> Unit,
            onComplete: (WebUiCommandResult) -> Unit,
        ) {
            thread(name = "remote-webui-spawn") {
                val result = runCatching {
                    call("spawn", command, timeout = false, onConnection = { socket ->
                        synchronized(lock) {
                            check(!closed)
                            connection = socket
                        }
                    }) { input ->
                        var exit: WebUiCommandResult? = null
                        while (exit == null) {
                            val (type, payload) = with(WearWebUiProtocol) { input.readFrame() }
                            when (type) {
                                WearWebUiProtocol.FRAME_STDOUT -> onStdout(payload.decodeToString())
                                WearWebUiProtocol.FRAME_STDERR -> onStderr(payload.decodeToString())
                                WearWebUiProtocol.FRAME_EXIT -> exit = WearWebUiProtocol.commandResult(payload.decodeToString())
                                else -> exit = WebUiCommandResult(-1, "", "")
                            }
                        }
                        exit
                    }
                }.getOrElse { WebUiCommandResult(-1, "", it.message.orEmpty()) }
                synchronized(lock) { connection = null }
                onComplete(result)
            }
        }

        override fun close() {
            synchronized(lock) {
                closed = true
                connection?.close()
            }
        }
    }

    override fun listModules(): String = runCatching { single("modules", "")?.decodeToString() }.getOrNull() ?: "[]"

    override fun openFile(path: String): InputStream? {
        val timing = FileTransferTiming("receive")
        return runCatching {
            requests.acquire()
            timing.acquired()
            var connection: BridgeConnection? = null
            var streaming = false
            try {
                connection = connect(WearWebUiProtocol.RPC_PATH)
                timing.connected()
                with(WearWebUiProtocol) {
                    connection.output.writeFrame(FRAME_OK, fileRequest(token, path).toString().toByteArray())
                }
                val activeConnection = connection
                fun next() = CompanionBridgeRepository.handshake(activeConnection.socket) {
                    with(WearWebUiProtocol) { activeConnection.input.readFileChunk(timing) }
                }
                fun acknowledge() = activeConnection.output.run {
                    writeBoolean(true)
                    flush()
                }
                val initial = next()
                if (initial.isEmpty()) {
                    acknowledge()
                    timing.finish("complete")
                    return@runCatching ByteArray(0).inputStream()
                }
                RemoteFileInputStream(initial, ::next, ::acknowledge, timing) {
                    try {
                        synchronized(connections) { fileStreams.remove(activeConnection) }
                        closeConnection(activeConnection)
                    } finally {
                        requests.release()
                    }
                }.also { stream ->
                    streaming = true
                    synchronized(connections) {
                        if (!closed) fileStreams[activeConnection] = stream
                        if (closed) stream.close()
                    }
                }
            } finally {
                if (!streaming) {
                    try {
                        connection?.let(::closeConnection)
                    } finally {
                        requests.release()
                    }
                }
            }
        }.onFailure { timing.finish("error") }.getOrNull()
    }

    override fun listPackages(type: String): String = runCatching { single("packages", type)?.decodeToString() }.getOrNull() ?: "[]"

    override fun getPackagesInfo(packageNamesJson: String): String = runCatching { single("packagesInfo", packageNamesJson)?.decodeToString() }.getOrNull() ?: "[]"

    override fun iconPng(packageName: String, size: Int): ByteArray? = runCatching { single("icon", packageName, size) }.getOrNull()

    /** Tells the watch the page was closed, so it ends the session and reloads its modules. */
    fun close() {
        val (active, files) = synchronized(connections) {
            if (closed) return
            closed = true
            (connections.toList() to fileStreams.values.toList()).also {
                connections.clear()
                fileStreams.clear()
            }
        }
        files.forEach { it.close() }
        // Closing the page also interrupts command reads which have no execution deadline.
        active.forEach { it.close() }
        transport.notifyClosed(peerAddress, token)
    }

    companion object {
        /** Claims only the session offered by the explicitly paired watch, off the main thread. */
        fun claim(transport: CompanionBridgeRepository, peerAddress: String): RemoteWebUiBackend? = runCatching {
            transport.connect(peerAddress, WearWebUiProtocol.CLAIM_PATH).use { connection ->
                val (type, payload) = CompanionBridgeRepository.handshake(connection.socket) {
                    with(WearWebUiProtocol) { connection.input.readFrame() }
                }
                if (type != WearWebUiProtocol.FRAME_OK) {
                    Log.w("RemoteWebUi", "Session claim rejected: frame=$type")
                    return null
                }
                val session = JSONObject(payload.decodeToString())
                val module = session.getString("module")
                require(module.isNotEmpty() && '/' !in module && module != "..") { "Invalid module" }
                RemoteWebUiBackend(transport, peerAddress, session.getString("token"), module, session.optString("name").ifEmpty { module })
            }
        }.onFailure { Log.w("RemoteWebUi", "Session claim failed", it) }.getOrNull()
    }
}

/** Reads decoded raw/gzip chunks on demand; only an explicit empty raw frame is EOF. */
internal class RemoteFileInputStream(
    initial: ByteArray,
    private val next: () -> ByteArray,
    private val acknowledge: () -> Unit,
    private val timing: FileTransferTiming,
    private val onClosed: () -> Unit,
) : InputStream() {
    private var chunk = initial
    private var offset = 0

    @Volatile private var closed = false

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
        try {
            while (!closed && offset >= chunk.size) {
                if (chunk.isEmpty()) {
                    acknowledge()
                    timing.finish("complete")
                    close()
                    return false
                }
                chunk = next()
                offset = 0
            }
            return !closed
        } catch (error: Exception) {
            timing.finish("error")
            close()
            throw error
        }
    }

    @Synchronized override fun close() {
        if (closed) return
        closed = true
        try {
            onClosed()
        } finally {
            timing.finish("closed")
        }
    }
}

/** The watch's answer to a phone claiming its pending session on [connection]. */
internal fun serveWebUiClaim(connection: BridgeConnection) {
    try {
        val output = connection.output
        val session = WearWebUiSession.claim(connection.peer)
        with(WearWebUiProtocol) {
            if (session == null) {
                output.writeFrame(FRAME_ERROR, ByteArray(0))
            } else {
                output.writeFrame(FRAME_OK, session.toString().toByteArray())
            }
        }
    } catch (error: Exception) {
        Log.w("RemoteWebUi", "Session claim response failed", error)
    } finally {
        connection.close()
    }
}

/**
 * Serves [backend] requests only for the phone and token that claimed the session.
 * File reads are restricted to the session module's webroot.
 */
internal suspend fun serveWebUiCall(
    connection: BridgeConnection,
    backend: WebUiBackend,
    spawnOnly: Boolean = false,
    ensurePackages: suspend () -> Unit,
) {
    try {
        val input = connection.input
        val output = connection.output
        with(WearWebUiProtocol) {
            val request = JSONObject(input.readFrame().second.decodeToString())
            val moduleId = WearWebUiSession.moduleFor(request.optString("token"), connection.peer)
            if (moduleId == null) {
                output.writeFrame(FRAME_ERROR, ByteArray(0))
                return
            }
            check(!spawnOnly || request.optString("op") == "spawn")
            val arg = request.optString("arg")
            fun answer(payload: ByteArray?) = if (payload == null) output.writeFrame(FRAME_ERROR, ByteArray(0)) else output.writeFrame(FRAME_OK, payload)
            when (request.optString("op")) {
                "exec" -> answer(backend.execute(arg).toJson().toByteArray())

                "modules" -> answer(backend.listModules().toByteArray())

                "packages" -> {
                    ensurePackages()
                    answer(backend.listPackages(arg).toByteArray())
                }

                "packagesInfo" -> {
                    ensurePackages()
                    answer(backend.getPackagesInfo(arg).toByteArray())
                }

                "icon" -> answer(backend.iconPng(arg, request.optInt("extra", 128)))

                "file" -> {
                    val webRoot = File("/data/adb/modules/$moduleId/webroot")
                    val file = File(arg).normalize()
                    val stream = if (file.path.startsWith(webRoot.path + "/")) backend.openFile(file.path) else null
                    if (stream == null) {
                        output.writeFrame(FRAME_ERROR, ByteArray(0))
                    } else {
                        val timing = FileTransferTiming("send")
                        try {
                            stream.use { source -> output.writeFileChunks(source, request, timing) }
                            // Wait for consumption; closing RFCOMM can discard queued bytes.
                            CompanionBridgeRepository.handshake(connection.socket) { check(input.readBoolean()) }
                            timing.finish("complete")
                        } finally {
                            timing.finish("interrupted")
                        }
                    }
                }

                "spawn" -> coroutineScope {
                    val streaming = async {
                        streamWebUiProcess(backend.spawn(arg)) { type, payload ->
                            CompanionBridgeRepository.handshake(connection.socket) { output.writeFrame(type, payload) }
                        }
                    }
                    // After the request, the phone only reads. EOF means the process lost its owner.
                    val disconnected = launch(Dispatchers.IO) {
                        try {
                            input.read()
                        } catch (_: IOException) {
                            // Closing our socket after a completed stream also wakes this reader.
                        } finally {
                            streaming.cancel()
                        }
                    }
                    try {
                        streaming.await()
                    } finally {
                        connection.close()
                        disconnected.cancel()
                    }
                }

                else -> answer(null)
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Log.w("RemoteWebUi", "Module RPC failed")
    } finally {
        connection.close()
    }
}
