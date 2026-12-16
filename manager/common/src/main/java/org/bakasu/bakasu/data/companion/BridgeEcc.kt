package org.bakasu.bakasu.data.companion

/**
 * Systematic Reed-Solomon codec over GF(2^8) (primitive polynomial 0x11D, first consecutive root 0).
 * Supports shortened codewords of up to 255 bytes total (data + parity) and corrects up to
 * `parityBytes / 2` arbitrary byte errors per block.
 */
internal class ReedSolomonCodec(private val parityBytes: Int) {
    companion object {
        private val exp = IntArray(512)
        private val log = IntArray(256)

        init {
            var value = 1
            for (i in 0 until 255) {
                exp[i] = value
                log[value] = i
                value = value shl 1
                if (value and 0x100 != 0) value = value xor 0x11D
            }
            for (i in 255 until 512) {
                exp[i] = exp[i - 255]
            }
        }

        private fun mul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]

        private fun div(a: Int, b: Int): Int = if (a == 0) 0 else exp[log[a] + 255 - log[b]]
    }

    private val generator = IntArray(parityBytes + 1).also { poly ->
        poly[0] = 1
        for (i in 0 until parityBytes) {
            val root = exp[i]
            for (j in i + 1 downTo 1) {
                poly[j] = poly[j] xor mul(poly[j - 1], root)
            }
        }
    }

    fun encode(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): ByteArray {
        require(length in 1..(255 - parityBytes))
        val out = ByteArray(length + parityBytes)
        System.arraycopy(data, offset, out, 0, length)
        val remainder = IntArray(parityBytes)
        for (i in 0 until length) {
            val feedback = (data[offset + i].toInt() and 0xFF) xor remainder[0]
            for (j in 0 until parityBytes - 1) {
                remainder[j] = remainder[j + 1] xor mul(generator[j + 1], feedback)
            }
            remainder[parityBytes - 1] = mul(generator[parityBytes], feedback)
        }
        for (i in 0 until parityBytes) {
            out[length + i] = remainder[i].toByte()
        }
        return out
    }

    /**
     * Decodes a systematic codeword of `dataLength + parityBytes` bytes.
     * Returns the corrected data bytes, or `null` if errors exceed correction capacity.
     */
    fun decode(codeword: ByteArray, offset: Int = 0, length: Int = codeword.size - offset): ByteArray? {
        val dataLength = length - parityBytes
        if (dataLength !in 1..(255 - parityBytes)) return null
        val syndromes = computeSyndromes(codeword, offset, length)
        if (syndromes.all { it == 0 }) return codeword.copyOfRange(offset, offset + dataLength)

        val locator = berlekampMassey(syndromes) ?: return null
        val errorCount = locator.size - 1
        val positions = chienSearch(locator, length)
        if (positions.size != errorCount) return null

        val evaluator = errorEvaluator(syndromes, locator)
        val corrected = codeword.copyOfRange(offset, offset + length)
        for (index in positions) {
            val power = length - 1 - index
            val x = exp[power]
            val xInv = if (power == 0) 1 else exp[255 - power]
            val denom = evaluateDerivative(locator, xInv)
            if (denom == 0) return null
            val magnitude = div(mul(x, evaluatePoly(evaluator, xInv)), denom)
            corrected[index] = ((corrected[index].toInt() and 0xFF) xor magnitude).toByte()
        }
        if (computeSyndromes(corrected, 0, length).any { it != 0 }) return null
        return corrected.copyOfRange(0, dataLength)
    }

    private fun computeSyndromes(block: ByteArray, offset: Int, length: Int): IntArray = IntArray(parityBytes) { root ->
        val alpha = exp[root]
        var sum = 0
        for (i in 0 until length) {
            sum = mul(sum, alpha) xor (block[offset + i].toInt() and 0xFF)
        }
        sum
    }

    private fun berlekampMassey(syndromes: IntArray): IntArray? {
        var current = intArrayOf(1)
        var previous = intArrayOf(1)
        var shift = 1
        var prevDiscrepancy = 1
        for (n in syndromes.indices) {
            var discrepancy = syndromes[n]
            for (i in 1 until current.size) {
                discrepancy = discrepancy xor mul(current[i], syndromes[n - i])
            }
            if (discrepancy == 0) {
                shift++
                continue
            }
            val factor = div(discrepancy, prevDiscrepancy)
            val updated = IntArray(maxOf(current.size, previous.size + shift))
            for (i in current.indices) updated[i] = current[i]
            for (i in previous.indices) updated[i + shift] = updated[i + shift] xor mul(factor, previous[i])
            if (2 * (current.size - 1) <= n) {
                previous = current
                prevDiscrepancy = discrepancy
                shift = 1
            } else {
                shift++
            }
            current = updated
        }
        val degree = current.size - 1
        if (degree > parityBytes / 2) return null
        return current
    }

    private fun chienSearch(locator: IntArray, length: Int): IntArray {
        val positions = IntArray(locator.size - 1)
        var count = 0
        for (index in 0 until length) {
            val power = length - 1 - index
            val xInv = if (power == 0) 1 else exp[255 - power]
            if (evaluatePoly(locator, xInv) != 0) continue
            if (count == positions.size) return IntArray(0)
            positions[count++] = index
        }
        return if (count == positions.size) positions else positions.copyOf(count)
    }

    private fun errorEvaluator(syndromes: IntArray, locator: IntArray): IntArray {
        val out = IntArray(parityBytes)
        for (i in locator.indices) {
            for (j in 0 until parityBytes - i) {
                out[i + j] = out[i + j] xor mul(locator[i], syndromes[j])
            }
        }
        return out
    }

    private fun evaluatePoly(poly: IntArray, x: Int): Int {
        var result = 0
        for (i in poly.lastIndex downTo 0) {
            result = mul(result, x) xor poly[i]
        }
        return result
    }

    private fun evaluateDerivative(poly: IntArray, x: Int): Int {
        val x2 = mul(x, x)
        var result = 0
        var i = poly.lastIndex
        if (i % 2 == 0) i--
        while (i >= 1) {
            result = mul(result, x2) xor poly[i]
            i -= 2
        }
        return result
    }
}

private val headerEcc = ReedSolomonCodec(4)
private val payloadEcc = ReedSolomonCodec(16)

internal fun encodeBridgeFrameHeader(header: ByteArray): ByteArray = headerEcc.encode(header)

internal fun decodeBridgeFrameHeader(codeword: ByteArray): ByteArray? = headerEcc.decode(codeword)

internal fun encodeBridgePayloadEcc(data: ByteArray): ByteArray {
    val blockCount = (data.size + 238) / 239
    val out = ByteArray(data.size + blockCount * 16)
    var src = 0
    var dst = 0
    while (src < data.size) {
        val chunk = minOf(239, data.size - src)
        val encoded = payloadEcc.encode(data, src, chunk)
        System.arraycopy(encoded, 0, out, dst, encoded.size)
        src += chunk
        dst += encoded.size
    }
    return out
}

internal fun decodeBridgePayloadEcc(encoded: ByteArray): ByteArray? {
    if (encoded.size <= 16) return null
    val fullBlocks = encoded.size / 255
    val rem = encoded.size % 255
    if (rem in 1..16) return null
    val dataSize = fullBlocks * 239 + if (rem > 0) rem - 16 else 0
    val out = ByteArray(dataSize)
    var src = 0
    var dst = 0
    while (src < encoded.size) {
        val blockLen = minOf(255, encoded.size - src)
        val decoded = payloadEcc.decode(encoded, src, blockLen) ?: return null
        System.arraycopy(decoded, 0, out, dst, decoded.size)
        src += blockLen
        dst += decoded.size
    }
    return out
}
