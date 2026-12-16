package org.bakasu.bakasu.data.companion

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
    val input = DecryptedSource(source, RecordCipher(readKey, Cipher.DECRYPT_MODE)).buffer()
    val output = EncryptedSink(sink, RecordCipher(writeKey, Cipher.ENCRYPT_MODE)).buffer()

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

private class EncryptedSink(
    private val output: BufferedSink,
    private val writer: RecordCipher,
) : ForwardingSink(output) {
    private val encoded by lazy { ByteArray(RecordCipher.RECORD_BYTES) }

    override fun write(source: Buffer, byteCount: Long) {
        var remaining = byteCount
        while (remaining > 0) {
            val size = minOf(remaining, RecordCipher.RECORD_BYTES.toLong())
            val raw = source.readByteArray(size)
            val encodedSize = if (size >= 256) Natives.transcodeZstd(raw, encoded, compress = true) else 0
            val compressed = encodedSize in 1 until raw.size
            val payloadSize = if (compressed) encodedSize else raw.size
            val header = (payloadSize + RecordCipher.TAG_BYTES) or (if (compressed) RecordCipher.ZSTD_FLAG else 0)
            val ciphertext = writer.transform(header, if (compressed) encoded else raw, payloadSize)
            output.writeShort(header).write(ciphertext)
            remaining -= size
        }
    }
}

private class DecryptedSource(
    private val input: BufferedSource,
    private val reader: RecordCipher,
) : ForwardingSource(input) {
    private val plaintext = Buffer()
    private val decoded by lazy { ByteArray(RecordCipher.RECORD_BYTES) }

    override fun read(sink: Buffer, byteCount: Long): Long {
        if (byteCount == 0L) return 0
        if (!plaintext.exhausted()) return plaintext.read(sink, byteCount)
        val header = input.readShort().toInt() and 0xffff
        val compressed = header and RecordCipher.ZSTD_FLAG != 0
        val size = header and RecordCipher.ZSTD_FLAG.inv()
        val payloadSize = size - RecordCipher.TAG_BYTES
        if (payloadSize !in 1..RecordCipher.RECORD_BYTES) throw IOException("Invalid bridge record length")
        val payload = reader.transform(header, input.readByteArray(size.toLong()), size)
        if (compressed) {
            val count = Natives.transcodeZstd(payload, decoded, compress = false)
            if (count <= payloadSize) throw IOException("Invalid Zstd bridge record")
            plaintext.write(decoded, 0, count)
        } else {
            plaintext.write(payload)
        }
        return plaintext.read(sink, byteCount)
    }
}

private class RecordCipher(key: ByteArray, private val mode: Int) {
    companion object {
        const val RECORD_BYTES = 16 * 1024
        const val TAG_BYTES = 16
        const val ZSTD_FLAG = 0x8000
    }

    private val keySpec = SecretKeySpec(key, "AES")
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private var sequence = 0L

    fun transform(header: Int, input: ByteArray, size: Int): ByteArray {
        check(sequence < Long.MAX_VALUE)
        val iv = ByteBuffer.allocate(12).putInt(0).putLong(sequence++).array()
        return try {
            cipher.init(mode, keySpec, GCMParameterSpec(TAG_BYTES * 8, iv))
            cipher.updateAAD(byteArrayOf((header ushr 8).toByte(), header.toByte()))
            cipher.doFinal(input, 0, size)
        } catch (error: GeneralSecurityException) {
            throw IOException("Bridge record authentication failed", error)
        }
    }
}
