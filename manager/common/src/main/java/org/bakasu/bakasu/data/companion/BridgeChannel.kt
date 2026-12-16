package org.bakasu.bakasu.data.companion

import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.ForwardingSink
import okio.ForwardingSource
import okio.buffer
import org.bakasu.bakasu.Natives

internal fun constantTimeEquals(actual: String, expected: String): Boolean = MessageDigest.isEqual(actual.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))

internal class BridgeKeyExchange {
    private val keys = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    val publicKey: String = Base64.getEncoder().encodeToString(keys.public.encoded)

    fun commitment(key: String): String = Base64.getEncoder().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(key.encodeToByteArray()),
    )

    fun agree(operation: BridgeOperation, peerKey: String, client: Boolean, input: BufferedSource, output: BufferedSink): BridgeChannel {
        val encoded = Base64.getDecoder().decode(peerKey)
        require(encoded.size == keys.public.encoded.size && Base64.getEncoder().encodeToString(encoded) == peerKey)
        val peer = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded))
        require(peer.encoded.contentEquals(encoded) && peerKey != publicKey)
        val shared = KeyAgreement.getInstance("ECDH").run {
            init(keys.private)
            doPhase(peer, true)
            generateSecret()
        }
        val clientKey = if (client) publicKey else peerKey
        val serverKey = if (client) peerKey else publicKey
        val transcript = "$BRIDGE_VERSION|${operation.name}|$clientKey|$serverKey"
        val salt = MessageDigest.getInstance("SHA-256").digest(transcript.encodeToByteArray())
        val extracted = hmac(salt, shared)
        fun derive(label: String) = hmac(extracted, label.encodeToByteArray() + 1.toByte())
        return BridgeChannel(
            input,
            output,
            clientKey,
            serverKey,
            Base64.getEncoder().encodeToString(derive("pairing")),
            derive(if (client) "server to client" else "client to server"),
            derive(if (client) "client to server" else "server to client"),
        )
    }

    private fun hmac(key: ByteArray, input: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, algorithm))
        doFinal(input)
    }
}

internal class BridgeChannel(
    source: BufferedSource,
    sink: BufferedSink,
    private val clientKey: String,
    private val serverKey: String,
    val pairingSecret: String,
    readKey: ByteArray,
    writeKey: ByteArray,
) {
    private val transport = EccFrameTransport(
        source,
        sink,
        RecordCipher(readKey, Cipher.DECRYPT_MODE),
        RecordCipher(writeKey, Cipher.ENCRYPT_MODE),
    )
    val input = DecryptedSource(source, transport).buffer()
    val output = EncryptedSink(sink, transport).buffer()

    fun proof(secret: String, role: String, operation: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return Base64.getEncoder().encodeToString(mac.doFinal("$role|$operation|$clientKey|$serverKey".toByteArray(Charsets.UTF_8)))
    }

    fun comparisonCode(operation: String): String {
        val digest = Base64.getDecoder().decode(proof(pairingSecret, "compare", operation))
        val number = ByteBuffer.wrap(digest).int.toUInt() % 1_000_000u
        return number.toString().padStart(6, '0')
    }
}

private class CachedFrame(val seq: Int, val header: ByteArray, val payload: ByteArray) {
    var retransmissions = 0
}

/**
 * Reliable, ECC-protected record transport over a bidirectional byte stream.
 * Each frame has a 12-byte header protected by RS(16, 12) and a payload protected by RS(255, 239).
 * Uncorrectable ECC errors or AES-GCM authentication failures automatically trigger a NACK frame
 * requesting retransmission of the affected sequence number.
 */
private class EccFrameTransport(
    private val input: BufferedSource,
    private val output: BufferedSink,
    private val reader: RecordCipher,
    private val writer: RecordCipher,
) {
    companion object {
        private const val MAGIC_0: Byte = 0x42
        private const val MAGIC_1: Byte = 0x53
        private const val FRAME_DATA: Byte = 1
        private const val FRAME_ACK: Byte = 2
        private const val FRAME_NACK: Byte = 3
        private const val MAX_ECC_PAYLOAD = 18 * 1024
        private const val WINDOW_SIZE = 4
        private const val MAX_RETRIES = 5
    }

    private val stateLock = Object()
    private val writeLock = Any()
    private val plaintext = Buffer()
    private val unacked = ArrayDeque<CachedFrame>()
    private val encoded by lazy { ByteArray(RecordCipher.RECORD_BYTES) }
    private val decoded by lazy { ByteArray(RecordCipher.RECORD_BYTES) }
    private var nextWriteSeq = 0
    private var expectedReadSeq = 0
    private var readRetries = 0
    private var reading = false
    private var eof = false
    private var readError: IOException? = null

    fun write(source: Buffer, byteCount: Long) {
        var remaining = byteCount
        while (remaining > 0) {
            awaitWindow(WINDOW_SIZE - 1)
            val size = minOf(remaining, RecordCipher.RECORD_BYTES.toLong())
            val raw = source.readByteArray(size)
            val encodedSize = if (size >= 256) Natives.transcodeZstd(raw, encoded, compress = true) else 0
            val compressed = encodedSize in 1 until raw.size
            val payloadSize = if (compressed) encodedSize else raw.size
            val recordHeader = (payloadSize + RecordCipher.TAG_BYTES) or (if (compressed) RecordCipher.ZSTD_FLAG else 0)
            val seq = nextWriteSeq++
            val ciphertext = writer.transform(seq, recordHeader, if (compressed) encoded else raw, payloadSize)
                ?: throw IOException("Bridge record encryption failed")
            val record = ByteArray(2 + ciphertext.size)
            record[0] = (recordHeader ushr 8).toByte()
            record[1] = recordHeader.toByte()
            System.arraycopy(ciphertext, 0, record, 2, ciphertext.size)
            val eccPayload = encodeBridgePayloadEcc(record)
            val frameHeader = buildFrameHeader(FRAME_DATA, seq, eccPayload.size)
            synchronized(stateLock) { unacked.addLast(CachedFrame(seq, frameHeader, eccPayload)) }
            sendRawFrame(frameHeader, eccPayload)
            remaining -= size
        }
    }

    fun flush() {
        awaitWindow(0)
    }

    fun read(sink: Buffer, byteCount: Long): Long {
        if (byteCount == 0L) return 0L
        while (true) {
            val shouldPump = synchronized(stateLock) {
                if (!plaintext.exhausted()) return plaintext.read(sink, byteCount)
                readError?.let { throw it }
                if (eof) return -1L
                if (reading) {
                    stateLock.wait()
                    false
                } else {
                    reading = true
                    true
                }
            }
            if (shouldPump) pumpOneFrame()
        }
    }

    private fun awaitWindow(maxUnacked: Int) {
        while (true) {
            val shouldPump = synchronized(stateLock) {
                if (unacked.size <= maxUnacked) return
                readError?.let { throw it }
                if (eof) throw EOFException("Bridge closed before frames were acknowledged")
                if (reading) {
                    stateLock.wait()
                    false
                } else {
                    reading = true
                    true
                }
            }
            if (shouldPump) pumpOneFrame()
        }
    }

    private fun pumpOneFrame() {
        try {
            val rawHeader = readFrameHeaderBytes()
            if (rawHeader == null) {
                synchronized(stateLock) { eof = true }
                return
            }
            val header = decodeBridgeFrameHeader(rawHeader)
            if (header == null || !isValidHeader(header)) {
                requestRetransmit(expectedReadSeq)
                resyncHeader()
                return
            }
            val type = header[2]
            val seq = ByteBuffer.wrap(header, 4, 4).int
            val payloadLen = ByteBuffer.wrap(header, 8, 4).int
            when (type) {
                FRAME_ACK -> handleAck(seq)
                FRAME_NACK -> handleNack(seq)
                FRAME_DATA -> handleData(seq, payloadLen)
                else -> requestRetransmit(expectedReadSeq)
            }
        } catch (error: IOException) {
            synchronized(stateLock) { readError = error }
        } finally {
            synchronized(stateLock) {
                reading = false
                stateLock.notifyAll()
            }
        }
    }

    private fun readFrameHeaderBytes(): ByteArray? {
        if (input.exhausted()) return null
        return input.readByteArray(16L)
    }

    private fun isValidHeader(header: ByteArray): Boolean {
        if (header[0] != MAGIC_0 || header[1] != MAGIC_1) return false
        val type = header[2]
        val payloadLen = ByteBuffer.wrap(header, 8, 4).int
        return when (type) {
            FRAME_DATA -> payloadLen in 1..MAX_ECC_PAYLOAD
            FRAME_ACK, FRAME_NACK -> payloadLen == 0
            else -> false
        }
    }

    private fun resyncHeader() {
        while (true) {
            val offset = input.indexOf(MAGIC_0)
            if (offset < 0L) return
            if (offset > 0L) input.skip(offset)
            val peek = input.peek()
            peek.skip(1)
            if (!peek.exhausted() && peek.readByte() == MAGIC_1) return
            input.skip(1)
        }
    }

    private fun handleAck(ackSeq: Int) {
        synchronized(stateLock) {
            while (unacked.isNotEmpty() && unacked.first().seq - ackSeq <= 0) {
                unacked.removeFirst()
            }
        }
    }

    private fun handleNack(nackSeq: Int) {
        val toResend = synchronized(stateLock) {
            val frames = unacked.filter { it.seq - nackSeq >= 0 }
            if (frames.isEmpty()) throw IOException("Bridge NACK for unavailable sequence $nackSeq")
            frames.forEach { frame ->
                if (++frame.retransmissions > MAX_RETRIES) throw IOException("Bridge retransmission limit exceeded")
            }
            frames
        }
        toResend.forEach { sendRawFrame(it.header, it.payload) }
    }

    private fun handleData(seq: Int, payloadLen: Int) {
        val rawPayload = input.readByteArray(payloadLen.toLong())
        if (seq - expectedReadSeq < 0) {
            sendControlFrame(FRAME_ACK, expectedReadSeq - 1)
            return
        }
        if (seq != expectedReadSeq) {
            requestRetransmit(expectedReadSeq)
            return
        }
        val decodedRecord = decodeBridgePayloadEcc(rawPayload)
        if (decodedRecord == null || decodedRecord.size < 2 + RecordCipher.TAG_BYTES) {
            requestRetransmit(expectedReadSeq)
            return
        }
        val recordHeader = ((decodedRecord[0].toInt() and 0xFF) shl 8) or (decodedRecord[1].toInt() and 0xFF)
        val compressed = recordHeader and RecordCipher.ZSTD_FLAG != 0
        val size = recordHeader and RecordCipher.ZSTD_FLAG.inv()
        val payloadSize = size - RecordCipher.TAG_BYTES
        if (payloadSize !in 1..RecordCipher.RECORD_BYTES || size != decodedRecord.size - 2) {
            requestRetransmit(expectedReadSeq)
            return
        }
        val ciphertext = decodedRecord.copyOfRange(2, decodedRecord.size)
        val payload = reader.transform(seq, recordHeader, ciphertext, size)
        if (payload == null) {
            requestRetransmit(expectedReadSeq)
            return
        }
        deliverPlaintext(seq, payload, payloadSize, compressed)
    }

    private fun deliverPlaintext(seq: Int, payload: ByteArray, payloadSize: Int, compressed: Boolean) {
        val data = if (compressed) {
            val count = Natives.transcodeZstd(payload, decoded, compress = false)
            if (count <= payloadSize) {
                requestRetransmit(expectedReadSeq)
                return
            }
            decoded.copyOf(count)
        } else {
            payload
        }
        synchronized(stateLock) {
            expectedReadSeq++
            readRetries = 0
            plaintext.write(data)
        }
        sendControlFrame(FRAME_ACK, seq)
    }

    private fun requestRetransmit(seq: Int) {
        if (++readRetries > MAX_RETRIES) throw IOException("Bridge ECC error correction failed after $MAX_RETRIES retries")
        sendControlFrame(FRAME_NACK, seq)
    }

    private fun sendControlFrame(type: Byte, seq: Int) {
        sendRawFrame(buildFrameHeader(type, seq, 0), null)
    }

    private fun buildFrameHeader(type: Byte, seq: Int, payloadLen: Int): ByteArray {
        val raw = ByteBuffer.allocate(12)
            .put(MAGIC_0)
            .put(MAGIC_1)
            .put(type)
            .put(0)
            .putInt(seq)
            .putInt(payloadLen)
            .array()
        return encodeBridgeFrameHeader(raw)
    }

    private fun sendRawFrame(header: ByteArray, payload: ByteArray?) {
        synchronized(writeLock) {
            output.write(header)
            if (payload != null) output.write(payload)
            output.flush()
        }
    }
}

private class EncryptedSink(
    output: BufferedSink,
    private val transport: EccFrameTransport,
) : ForwardingSink(output) {
    override fun write(source: Buffer, byteCount: Long) {
        transport.write(source, byteCount)
    }

    override fun flush() {
        transport.flush()
    }
}

private class DecryptedSource(
    input: BufferedSource,
    private val transport: EccFrameTransport,
) : ForwardingSource(input) {
    override fun read(sink: Buffer, byteCount: Long): Long = transport.read(sink, byteCount)
}

private class RecordCipher(key: ByteArray, private val mode: Int) {
    companion object {
        const val RECORD_BYTES = 16 * 1024
        const val TAG_BYTES = 16
        const val ZSTD_FLAG = 0x8000
    }

    private val keySpec = SecretKeySpec(key, "AES")
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")

    fun transform(sequence: Int, header: Int, input: ByteArray, size: Int): ByteArray? {
        val iv = ByteBuffer.allocate(12).putInt(0).putLong(sequence.toLong() and 0xFFFFFFFFL).array()
        return try {
            cipher.init(mode, keySpec, GCMParameterSpec(TAG_BYTES * 8, iv))
            cipher.updateAAD(byteArrayOf((header ushr 8).toByte(), header.toByte()))
            cipher.doFinal(input, 0, size)
        } catch (_: GeneralSecurityException) {
            null
        }
    }
}
