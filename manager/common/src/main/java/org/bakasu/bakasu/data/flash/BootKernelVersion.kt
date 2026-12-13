package org.bakasu.bakasu.data.flash

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.io.IOUtils
import org.apache.commons.io.input.BoundedInputStream
import org.bakasu.bakasu.parseKmi

private val banner = Regex("""Linux version ([^\s\x00]+)[\s\x00]""")

/** The selected boot image can have a different KMI generation from the running kernel. */
internal fun parseKmiFromBoot(file: File): String? = try {
    file.inputStream().use { input ->
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        IOUtils.readFully(input, header.array())
        if (String(header.array(), 0, 8, Charsets.US_ASCII) != "ANDROID!") return null
        val kernelSize = header.getInt(8)
        val offset = when (header.getInt(40)) {
            in 0..2 -> header.getInt(36)
            3, 4 -> 4096
            else -> return null
        }
        if (offset < 1632 || kernelSize <= 0 || offset.toLong() + kernelSize > file.length()) return null
        input.channel.position(offset.toLong())
        val kernel = BoundedInputStream.builder().setInputStream(input).setMaxCount(kernelSize.toLong()).get().buffered()
        kernel.mark(6)
        val magic = ByteArray(6)
        IOUtils.readFully(kernel, magic)
        kernel.reset()
        val stream = when {
            GzipCompressorInputStream.matches(magic, magic.size) -> GZIPInputStream(kernel)

            XZCompressorInputStream.matches(magic, magic.size) -> XZCompressorInputStream.builder()
                .setInputStream(kernel)
                .setMemoryLimitKiB(64 * 1024)
                .get()

            FramedLZ4CompressorInputStream.matches(magic, magic.size) -> FramedLZ4CompressorInputStream(kernel)

            else -> kernel
        }
        stream.use { scanKernelBanner(it) }
    }
} catch (_: IOException) {
    null
}

private fun scanKernelBanner(input: InputStream): String? {
    val buffer = ByteArray(64 * 1024)
    var tail = ""
    // Bound decompression and retain enough bytes for a release crossing a read boundary.
    repeat(1024) {
        val size = IOUtils.read(input, buffer)
        if (size == 0) return null
        val text = tail + String(buffer, 0, size, Charsets.ISO_8859_1)
        for (match in banner.findAll(text)) {
            parseKmi(match.groupValues[1])?.let { return it }
        }
        tail = text.takeLast(128)
    }
    return null
}
