package org.bakasu.bakasu.data.module.actions

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

internal const val MAX_ARCHIVE = 256L * 1024 * 1024
internal const val MAX_EXPANDED = 1024L * 1024 * 1024

// Greedy wildcard matching with bounded backtracking to the last '*'; no regex compilation.
internal fun glob(pattern: String, value: String): Boolean {
    var p = 0
    var v = 0
    var star = -1
    var consumed = 0
    fun wildcardChar(cp: Int) = cp != 10 && cp != 13 && cp != 0x85 && cp != 0x2028 && cp != 0x2029
    while (v < value.length) {
        val cp = value.codePointAt(v)
        val token = if (p < pattern.length) pattern.codePointAt(p) else -1
        when {
            token == '*'.code -> {
                star = p++
                consumed = v
            }

            token == '?'.code && wildcardChar(cp) || token >= 0 && token != '?'.code && token == cp -> {
                p += Character.charCount(token)
                v += Character.charCount(cp)
            }

            star >= 0 && consumed < value.length && wildcardChar(value.codePointAt(consumed)) -> {
                p = star + 1
                consumed += Character.charCount(value.codePointAt(consumed))
                v = consumed
            }

            else -> return false
        }
    }
    while (p < pattern.length && pattern[p] == '*') p++
    return p == pattern.length
}

internal data class ModuleProperties(val id: String, val version: String, val code: Int)
internal fun sha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            md.update(buffer, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
}

internal fun copyLimited(input: InputStream, output: OutputStream, max: Long): Long {
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return total
        total += n
        require(total <= max) { "Artifact exceeds size limit" }
        output.write(buffer, 0, n)
    }
}

internal object ActionsArchive {
    private fun centralEntries(zip: ZipFile): Map<String, ZipEntry> {
        val seen = LinkedHashMap<String, ZipEntry>()
        var size = 0L
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            val name = entry.name
            require(
                seen.size < 20000 && name.length <= 4096 && name.isNotEmpty() &&
                    !name.startsWith('/') && !name.contains('\\') && !name.contains(':') &&
                    !name.contains('\u0000') && name.split('/').none { it == ".." || it == "." } &&
                    seen.put(name, entry) == null,
            ) { "Unsafe or duplicate ZIP entry" }
            require(entry.size in 0..MAX_EXPANDED && size <= MAX_EXPANDED - entry.size) { "ZIP expansion limit exceeded" }
            size += entry.size
        }
        return seen
    }

    private fun parseProperties(raw: ByteArrayOutputStream): ModuleProperties {
        val text = raw.toString("UTF-8").removePrefix("\uFEFF")
        val values = mutableMapOf<String, String>()
        val protected = setOf("id", "version", "versionCode")
        text.lineSequence().forEach { line ->
            val key = line.substringBefore('=', "").trim()
            if (key in protected) {
                require(key !in values) { "Duplicate module property" }
                values[key] = line.substringAfter('=').trim()
            }
        }
        // ksud uses a Java-properties-compatible parser; reject alternate/duplicate protected keys
        // that could disagree with the simple module.prop interpretation.
        val parsed = object : java.util.Properties() {
            override fun put(key: Any, value: Any): Any? {
                require(key !in protected || !containsKey(key)) { "Duplicate module property" }
                return super.put(key, value)
            }
        }
        parsed.load(text.reader())
        require(protected.all { parsed.getProperty(it)?.trim() == values[it] }) { "Ambiguous module properties" }
        val id = values["id"] ?: error("Missing module ID")
        val version = values["version"] ?: error("Missing module version")
        val code = values["versionCode"]?.toIntOrNull() ?: error("Invalid module versionCode")
        require(id.matches(Regex("[a-zA-Z][a-zA-Z0-9._-]*")) && code >= 0)
        return ModuleProperties(id, version, code)
    }

    private fun properties(zip: ZipFile, entries: Map<String, ZipEntry>): ModuleProperties? {
        val entry = entries["module.prop"] ?: return null
        require(!entry.isDirectory && entry.size in 1..65536) { "Invalid module.prop size" }
        val raw = ByteArrayOutputStream()
        zip.getInputStream(entry).use { copyLimited(it, raw, 65536) }
        return parseProperties(raw)
    }

    fun inspect(file: File): ModuleProperties? = ZipFile(file).use { zip -> properties(zip, centralEntries(zip)) }

    private fun verify(file: File, central: Map<String, ZipEntry>, expected: ModuleProperties?) {
        // BusyBox reads local headers while ZipFile indexes central headers. Check both views
        // in the same streaming pass used for decompressed-size/CRC verification.
        val seen = HashSet<String>()
        var total = 0L
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            val buffer = ByteArray(65536)
            while (true) {
                val local = zip.nextEntry ?: break
                val entry = central[local.name] ?: throw ZipException("ZIP local/central entry mismatch")
                require(seen.add(local.name) && local.method == entry.method) { "ZIP local/central entry mismatch" }
                val raw = if (local.name == "module.prop") ByteArrayOutputStream() else null
                val crc = CRC32()
                var count = 0L
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    count += n
                    total += n
                    require(count <= entry.size && total <= MAX_EXPANDED) { "ZIP expansion limit exceeded" }
                    crc.update(buffer, 0, n)
                    if (raw != null) {
                        require(count <= 65536)
                        raw.write(buffer, 0, n)
                    }
                }
                require(
                    count == entry.size && crc.value == entry.crc && local.size == entry.size &&
                        local.crc == entry.crc && local.compressedSize == entry.compressedSize,
                ) { "ZIP local/central size or CRC mismatch" }
                if (raw != null) require(parseProperties(raw) == expected) { "ZIP local/central module properties differ" }
                zip.closeEntry()
            }
        }
        require(seen.size == central.size) { "ZIP local/central entry count mismatch" }
    }

    data class Selected(val file: File, val properties: ModuleProperties)

    // Never extract using an archive-supplied path. Only selected nested ZIPs are copied.
    fun selectVerified(outer: File, work: File, id: String, inner: String): Selected {
        var match: Selected? = null
        var selectedEntries: Map<String, ZipEntry>? = null
        var budget = MAX_ARCHIVE * 2
        var nested = 0
        fun visit(file: File, name: String, depth: Int) {
            ZipFile(file).use { zip ->
                val entries = centralEntries(zip)
                val props = properties(zip, entries)
                if (props != null) {
                    if (props.id == id && (inner.isBlank() || glob(inner, name.substringAfterLast('/')))) {
                        require(match == null) { "Multiple module ZIPs match; specify inner ZIP pattern" }
                        match = Selected(file, props)
                        selectedEntries = entries
                    }
                    return
                }
                if (depth >= 2) return
                for (entry in entries.values) {
                    if (entry.isDirectory || !entry.name.endsWith(".zip", true)) continue
                    require(++nested <= 32 && entry.size in 1..minOf(budget, MAX_ARCHIVE)) { "Too many or oversized nested ZIPs" }
                    val child = File.createTempFile("nested-", ".zip", work)
                    val written = zip.getInputStream(entry).use { input -> child.outputStream().use { copyLimited(input, it, minOf(budget, MAX_ARCHIVE)) } }
                    budget -= written
                    visit(child, entry.name, depth + 1)
                }
            }
        }
        visit(outer, "artifact.zip", 0)
        val selected = match ?: error("No module ZIP matching $id")
        verify(selected.file, checkNotNull(selectedEntries), selected.properties)
        return selected
    }
}
