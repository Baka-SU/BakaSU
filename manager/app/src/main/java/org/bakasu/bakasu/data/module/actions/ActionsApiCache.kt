package org.bakasu.bakasu.data.module.actions

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal fun moveReplacing(from: File, to: File) {
    try {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

internal data class ActionsResponse(
    val value: String,
    val etag: String?,
    val time: Long,
    val status: Int,
    val next: Boolean,
)

// Accessed only from the API's I/O state lock. Entries are disposable, not durable user data.
internal class ActionsApiCache(
    private val dir: File,
    private val maxEntries: Int = ACTIONS_CACHE_ENTRIES,
    private val maxBytes: Long = ACTIONS_CACHE_BYTES,
) {
    private val index = LinkedHashMap<String, Long>(16, .75f, true)
    private var bytes = 0L
    init {
        dir.listFiles()?.sortedBy { it.lastModified() }?.forEach { file ->
            if (file.extension == "cache" && file.isFile) {
                val size = file.length()
                index[file.name] = size
                bytes += size
            } else if (file.name.endsWith(".tmp")) {
                file.delete()
            }
        }
        trim()
    }

    private fun file(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return File(dir, "$hash.cache")
    }

    private fun DataOutputStream.text(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.text(fileSize: Long): String {
        val size = readInt()
        require(size >= 0 && size.toLong() <= minOf(fileSize, maxBytes))
        return String(ByteArray(size).also { readFully(it) }, Charsets.UTF_8)
    }

    fun get(key: String): ActionsResponse? {
        val file = file(key)
        val size = index[file.name] ?: return null
        return try {
            require(file.length() == size && size <= maxBytes)
            val result = DataInputStream(file.inputStream().buffered()).use { input ->
                require(input.readInt() == 1 && input.text(size) == key)
                val time = input.readLong()
                val status = input.readInt()
                val next = input.readBoolean()
                val etag = input.text(size).takeIf { it.isNotBlank() }
                require(status == 200 || status == 404)
                ActionsResponse(input.text(size), etag, time, status, next).also { require(input.read() == -1) }
            }
            file.setLastModified(System.currentTimeMillis())
            result
        } catch (_: Exception) {
            remove(key)
            null
        }
    }

    fun remove(key: String) = removeFile(file(key).name)

    private fun removeFile(name: String) {
        val file = File(dir, name)
        if (!file.exists() || file.delete()) bytes -= index.remove(name) ?: 0L
    }

    fun put(key: String, value: ActionsResponse) {
        runCatching {
            dir.mkdirs()
            val file = file(key)
            val temp = File(dir, file.name + ".tmp")
            try {
                DataOutputStream(temp.outputStream().buffered()).use { output ->
                    output.writeInt(1)
                    output.text(key)
                    output.writeLong(value.time)
                    output.writeInt(value.status)
                    output.writeBoolean(value.next)
                    output.text(value.etag.orEmpty())
                    output.text(value.value)
                }
                val size = temp.length()
                if (size > maxBytes) {
                    remove(key)
                    return
                }
                moveReplacing(temp, file)
                bytes += size - (index.put(file.name, size) ?: 0L)
                file.setLastModified(System.currentTimeMillis())
                trim()
            } finally {
                temp.delete()
            }
        }
    }

    private fun trim() {
        while (index.size > maxEntries || bytes > maxBytes) {
            val eldest = index.entries.first()
            val count = index.size
            removeFile(eldest.key)
            if (index.size == count) break
        }
    }
}
