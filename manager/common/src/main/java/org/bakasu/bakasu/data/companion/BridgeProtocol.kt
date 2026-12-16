package org.bakasu.bakasu.data.companion

import java.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import okio.BufferedSink
import okio.BufferedSource
import org.bakasu.bakasu.domain.model.BridgeAction
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.model.WebUiCommandResult

// protocol version, increase when change to bridge protocol
internal const val BRIDGE_VERSION = 2
internal const val CHUNK_SIZE = 64 * 1024
private const val MAX_MESSAGE_BYTES = 8 * 1024 * 1024

@Serializable
internal enum class BridgeOperation { HANDOFF, CLAIM, RPC, SPAWN, CLOSED }

/**
 * Declare BakaSU Companion device RFCOMM protocol
 *
 * Messages for link handoffs and remote WebUI sessions between a watch and phone.
 * Each RFCOMM connection carries one [BridgeOperation]. After [Hello], [Challenge]
 * and [KeyShare], [BridgeChannel] encrypts the rest of the stream.
 * Each record has a big-endian 16-bit header authenticated as GCM additional data.
 * The low 15 bits count ciphertext bytes including the tag. The high bit marks
 * a single Zstd frame, used only when smaller than the original (at most 16 KiB).
 *
 * Each message is one LF-terminated UTF-8 JSON line. After [Chunk] or [IconData],
 * read exactly `size` binary bytes before reading the next line.
 *
 * Never log raw messages. They may contain session tokens or command output.
 */
@Serializable
internal sealed interface BridgeMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(val version: Int, val operation: BridgeOperation, val commitment: String) : BridgeMessage

    @Serializable
    @SerialName("challenge")
    data class Challenge(val publicKey: String) : BridgeMessage

    @Serializable
    @SerialName("keyShare")
    data class KeyShare(val publicKey: String) : BridgeMessage

    @Serializable
    @SerialName("proof")
    data class Proof(val proof: String) : BridgeMessage

    @Serializable
    @SerialName("handoff")
    data class Handoff(val action: BridgeAction, val value: String, val title: String, val proof: String) : BridgeMessage

    @Serializable
    @SerialName("waiting")
    data class Waiting(val requiresConfirmation: Boolean) : BridgeMessage

    @Serializable
    @SerialName("confirmed")
    data object Confirmed : BridgeMessage

    @Serializable
    @SerialName("approved")
    data class Approved(val proof: String) : BridgeMessage

    @Serializable
    @SerialName("ack")
    data object Ack : BridgeMessage

    @Serializable
    @SerialName("ready")
    data class Ready(
        val wifiDirectHost: String? = null,
        val mainPort: Int? = null,
        val spawnPort: Int? = null,
    ) : BridgeMessage

    @Serializable
    @SerialName("wifiDirectUpgrade")
    data object WifiDirectUpgrade : BridgeMessage

    @Serializable
    @SerialName("wifiDirectOffer")
    data class WifiDirectOffer(val ssid: String, val passphrase: String, val groupOwnerHost: String) : BridgeMessage

    @Serializable
    @SerialName("wifiDirectFallback")
    data object WifiDirectFallback : BridgeMessage

    @Serializable
    @SerialName("opened")
    data object Opened : BridgeMessage

    @Serializable
    @SerialName("error")
    data class Error(val reason: BridgeFailure) : BridgeMessage

    @Serializable
    @SerialName("session")
    data class Session(val token: String, val module: String, val name: String) : BridgeMessage

    @Serializable
    @SerialName("close")
    data class Close(val token: String) : BridgeMessage

    @Serializable
    sealed interface Request : BridgeMessage {
        val token: String
    }

    @Serializable
    @SerialName("exec")
    data class Exec(override val token: String, val command: String) : Request

    @Serializable
    @SerialName("spawn")
    data class Spawn(override val token: String, val command: String) : Request

    @Serializable
    @SerialName("modules")
    data class Modules(override val token: String) : Request

    @Serializable
    @SerialName("packages")
    data class Packages(override val token: String, val filter: String) : Request

    @Serializable
    @SerialName("packagesInfo")
    data class PackagesInfo(override val token: String, val names: List<String>) : Request

    @Serializable
    @SerialName("icon")
    data class Icon(override val token: String, val packageName: String, val size: Int) : Request

    @Serializable
    @SerialName("file")
    data class FileRequest(override val token: String, val path: String) : Request

    @Serializable
    @SerialName("items")
    data class Items(val items: JsonArray) : BridgeMessage

    @Serializable
    @SerialName("stdout")
    data class Stdout(val text: String) : BridgeMessage

    @Serializable
    @SerialName("stderr")
    data class Stderr(val text: String) : BridgeMessage

    @Serializable
    @SerialName("exit")
    data class Exit(val result: WebUiCommandResult) : BridgeMessage

    @Serializable
    @SerialName("iconData")
    data class IconData(val size: Int) : BridgeMessage {
        init {
            require(size in 0..MAX_MESSAGE_BYTES)
        }
    }

    @Serializable
    @SerialName("chunk")
    data class Chunk(val size: Int) : BridgeMessage {
        init {
            require(size in 1..CHUNK_SIZE)
        }
    }

    @Serializable
    @SerialName("fileEnd")
    data object FileEnd : BridgeMessage
}

internal fun BufferedSink.writeMessage(message: BridgeMessage, body: ByteArray? = null) {
    val bodySize = when (message) {
        is BridgeMessage.Chunk -> message.size
        is BridgeMessage.IconData -> message.size
        else -> null
    }
    require(body?.size == bodySize)
    val line = Json.encodeToString(BridgeMessage.serializer(), message).encodeToByteArray()
    require(line.size <= MAX_MESSAGE_BYTES) { "Bridge message too large" }
    write(line)
    writeByte('\n'.code)
    if (body != null) write(body)
    flush()
}

internal fun BufferedSource.readMessage(limit: Int = MAX_MESSAGE_BYTES): BridgeMessage {
    val size = indexOf('\n'.code.toByte(), 0L, limit + 1L)
    if (size < 0) throw IOException("Missing or oversized bridge message")
    val line = readUtf8(size)
    skip(1)
    return try {
        Json.decodeFromString(BridgeMessage.serializer(), line)
    } catch (_: IllegalArgumentException) {
        throw IOException("Invalid bridge message")
    }
}

internal fun BufferedSource.readControl(): BridgeMessage = readMessage(256 * 1024)

internal inline fun <reified T : BridgeMessage> BufferedSource.expect(): T = readControl() as? T ?: throw IOException("Unexpected bridge message")
