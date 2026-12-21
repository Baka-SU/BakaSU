package org.bakasu.bakasu.data.module.actions

import java.io.File
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.requireActions

// Files without a reusable marker may still be referenced by a restored installation route.
// Never select them for size-based eviction. In-process handoffs also survive age cleanup.
internal class PreparedArtifactCache(
    private val directory: File,
    private val maxBytes: Long = 512L * 1024 * 1024,
) {
    private val active = mutableSetOf<String>()
    private fun marker(file: File) = File(directory, file.nameWithoutExtension + ".reusable")
    fun metadata(file: File) = File(directory, file.nameWithoutExtension + ".json")
    private fun archives() = directory.listFiles().orEmpty().filter { it.isFile && it.extension == "zip" }

    @Synchronized
    fun isReusable(file: File): Boolean = file.name !in active && marker(file).isFile

    @Synchronized
    fun protect(file: File) {
        requireActions(file.isFile, R.string.actions_prepared_missing)
        val marker = marker(file)
        requireActions(!marker.exists() || marker.delete(), R.string.actions_protect_failed)
        active += file.name
        touch(file)
    }

    @Synchronized
    fun release(file: File) {
        active -= file.name
        if (file.isFile) {
            touch(file)
            marker(file).createNewFile()
        }
    }

    private fun touch(file: File) {
        val now = System.currentTimeMillis()
        file.setLastModified(now)
        metadata(file).setLastModified(now)
    }

    private fun delete(file: File): Boolean {
        if (!file.delete()) return false
        metadata(file).delete()
        marker(file).delete()
        return true
    }

    @Synchronized
    fun cleanupExpired(now: Long = System.currentTimeMillis()) {
        val cutoff = now - 2 * 86400_000L
        // Retain the existing two-day grace period for handoffs abandoned across process death.
        archives().filter { it.name !in active && it.lastModified() < cutoff }.forEach { delete(it) }
        directory.listFiles().orEmpty().filter {
            it.isFile && it.extension in setOf("json", "reusable") && it.lastModified() < cutoff &&
                !File(directory, it.nameWithoutExtension + ".zip").exists()
        }.forEach { it.delete() }
    }

    @Synchronized
    fun trim() {
        val files = archives()
        var bytes = files.sumOf { it.length() }
        for (file in files.filter(::isReusable).sortedBy { it.lastModified() }) {
            if (bytes <= maxBytes) break
            val size = file.length()
            if (delete(file)) bytes -= size
        }
        // Protected handoffs can temporarily exceed the target; do not delete live install URIs.
    }
}
