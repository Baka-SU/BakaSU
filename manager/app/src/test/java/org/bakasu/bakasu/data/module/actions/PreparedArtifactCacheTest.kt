package org.bakasu.bakasu.data.module.actions

import java.io.File
import java.nio.file.Files
import org.junit.Test

class PreparedArtifactCacheTest {
    @Test
    fun trimEvictsOldestReusableFilesAndKeepsHandoffs() {
        val dir = Files.createTempDirectory("bakasu-prepared-cache-test").toFile()
        try {
            val cache = PreparedArtifactCache(dir, maxBytes = 16)
            val pending = File(dir, "pending.zip").apply { writeBytes(ByteArray(8)) }
            val old = File(dir, "old.zip").apply { writeBytes(ByteArray(8)) }
            val recent = File(dir, "recent.zip").apply { writeBytes(ByteArray(8)) }
            cache.metadata(old).writeText("metadata")
            cache.protect(pending)
            cache.release(old)
            cache.release(recent)
            check(old.setLastModified(1000L))
            check(recent.setLastModified(2000L))
            cache.trim()
            check(pending.exists() && recent.exists() && !old.exists())
            check(!cache.metadata(old).exists() && !File(dir, "old.reusable").exists())

            // A new process must not mistake a pending handoff for reusable cache data.
            val restored = PreparedArtifactCache(dir, maxBytes = 8)
            check(!restored.isReusable(pending))
            restored.trim()
            check(pending.exists() && !recent.exists())
            restored.protect(pending)
            restored.release(pending)
            check(restored.isReusable(pending))
            restored.protect(pending)
            check(!restored.isReusable(pending))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun cleanupExpiresAbandonedHandoffsButProtectsActiveFiles() {
        val dir = Files.createTempDirectory("bakasu-prepared-expiry-test").toFile()
        try {
            val cache = PreparedArtifactCache(dir, maxBytes = 0)
            val active = File(dir, "active.zip").apply { writeBytes(ByteArray(8)) }
            val abandoned = File(dir, "abandoned.zip").apply { writeBytes(ByteArray(8)) }
            cache.protect(active)
            check(active.setLastModified(1000L))
            check(abandoned.setLastModified(1000L))
            cache.trim()
            check(active.exists() && abandoned.exists())
            cache.cleanupExpired(now = 3 * 86400_000L)
            check(active.exists() && !abandoned.exists())
            cache.release(active)
            cache.trim()
            check(!active.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
