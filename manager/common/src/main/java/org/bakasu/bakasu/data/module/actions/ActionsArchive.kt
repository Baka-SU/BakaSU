package org.bakasu.bakasu.data.module.actions

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsFailure
import org.bakasu.bakasu.domain.model.requireActions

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
        requireActions(total <= max, R.string.actions_size_limit)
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
            requireActions(
                seen.size < 20000 && name.length <= 4096 && name.isNotEmpty() &&
                    !name.startsWith('/') && !name.contains('\\') && !name.contains(':') &&
                    !name.contains('\u0000') && name.split('/').none { it == ".." || it == "." } &&
                    seen.put(name, entry) == null,
                R.string.actions_unsafe_zip,
            )
            requireActions(entry.size in 0..MAX_EXPANDED && size <= MAX_EXPANDED - entry.size, R.string.actions_expansion_limit)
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
                requireActions(key !in values, R.string.actions_duplicate_prop)
                values[key] = line.substringAfter('=').trim()
            }
        }
        // ksud uses a Java-properties-compatible parser; reject alternate/duplicate protected keys
        // that could disagree with the simple module.prop interpretation.
        val parsed = object : java.util.Properties() {
            override fun put(key: Any, value: Any): Any? {
                requireActions(key !in protected || !containsKey(key), R.string.actions_duplicate_prop)
                return super.put(key, value)
            }
        }
        parsed.load(text.reader())
        requireActions(protected.all { parsed.getProperty(it)?.trim() == values[it] }, R.string.actions_invalid_prop)
        val id = values["id"] ?: throw ActionsFailure(R.string.actions_invalid_prop)
        val version = values["version"] ?: throw ActionsFailure(R.string.actions_invalid_prop)
        val code = values["versionCode"]?.toIntOrNull() ?: throw ActionsFailure(R.string.actions_invalid_prop)
        requireActions(id.matches(Regex("[a-zA-Z][a-zA-Z0-9._-]*")) && code >= 0, R.string.actions_invalid_prop)
        return ModuleProperties(id, version, code)
    }

    private fun properties(zip: ZipFile, entries: Map<String, ZipEntry>): ModuleProperties? {
        val entry = entries["module.prop"] ?: return null
        requireActions(!entry.isDirectory && entry.size in 1..65536, R.string.actions_invalid_prop)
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
                val entry = central[local.name] ?: throw ActionsFailure(R.string.actions_zip_mismatch)
                requireActions(seen.add(local.name) && local.method == entry.method, R.string.actions_zip_mismatch)
                val raw = if (local.name == "module.prop") ByteArrayOutputStream() else null
                val crc = CRC32()
                var count = 0L
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    count += n
                    total += n
                    requireActions(count <= entry.size && total <= MAX_EXPANDED, R.string.actions_expansion_limit)
                    crc.update(buffer, 0, n)
                    if (raw != null) {
                        requireActions(count <= 65536, R.string.actions_invalid_prop)
                        raw.write(buffer, 0, n)
                    }
                }
                requireActions(
                    count == entry.size && crc.value == entry.crc && local.size == entry.size &&
                        local.crc == entry.crc && local.compressedSize == entry.compressedSize,
                    R.string.actions_zip_mismatch,
                )
                if (raw != null) requireActions(parseProperties(raw) == expected, R.string.actions_zip_mismatch)
                zip.closeEntry()
            }
        }
        requireActions(seen.size == central.size, R.string.actions_zip_mismatch)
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
                        requireActions(match == null, R.string.actions_multiple_zips)
                        match = Selected(file, props)
                        selectedEntries = entries
                    }
                    return
                }
                if (depth >= 2) return
                for (entry in entries.values) {
                    if (entry.isDirectory || !entry.name.endsWith(".zip", true)) continue
                    requireActions(++nested <= 32 && entry.size in 1..minOf(budget, MAX_ARCHIVE), R.string.actions_nested_limit)
                    val child = File.createTempFile("nested-", ".zip", work)
                    val written = zip.getInputStream(entry).use { input -> child.outputStream().use { copyLimited(input, it, minOf(budget, MAX_ARCHIVE)) } }
                    budget -= written
                    visit(child, entry.name, depth + 1)
                }
            }
        }
        visit(outer, "artifact.zip", 0)
        val selected = match ?: throw ActionsFailure(R.string.actions_no_module_zip, id)
        verify(selected.file, checkNotNull(selectedEntries), selected.properties)
        return selected
    }
}
