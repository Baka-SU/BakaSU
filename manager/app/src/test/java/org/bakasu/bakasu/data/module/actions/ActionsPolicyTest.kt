package org.bakasu.bakasu.data.module.actions

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test

private fun zip(file: File, vararg files: Pair<String, ByteArray>) {
    ZipOutputStream(file.outputStream()).use { out ->
        files.forEach { (name, bytes) ->
            out.putNextEntry(ZipEntry(name))
            out.write(bytes)
            out.closeEntry()
        }
    }
}

class ActionsPolicyTest {
    @Test fun paginationBudgetAndRatePolicy() {
        check(ACTIONS_PAGE_SIZE == 100 && ACTIONS_RUN_PAGES == 5 && ACTIONS_ARTIFACT_PAGES == 3)
        check(exactArtifactName("Vector-Release") == "Vector-Release")
        check(exactArtifactName("Vector-*-Release") == null && exactArtifactName("a?.zip") == null)
        check(hasNextPage("<https://api.github.com/x?page=2>; rel=\"next\", <https://api.github.com/x?page=5>; rel=\"last\""))
        check(!hasNextPage("<https://api.github.com/x?page=1>; rel=\"prev\""))
        check(!hasNextPage(null))
        check(newerRun(100, 2, 100, 1))
        check(!newerRun(100, 1, 100, 1))
        check(!newerRun(99, 8, 100, 1))
        val firstSearch = RunInvestigations()
        for (run in 1L..10L) {
            firstSearch.beforeRequest(run)
            firstSearch.beforeRequest(run)
        }
        check(runCatching { firstSearch.beforeRequest(11) }.exceptionOrNull() is IncompleteActionsSearch)
        // A refresh reads ten fresh entries without calling beforeRequest; ten more runs are available.
        val secondSearch = RunInvestigations()
        for (run in 11L..20L) secondSearch.beforeRequest(run)
        check(runCatching { secondSearch.beforeRequest(21) }.exceptionOrNull() is IncompleteActionsSearch)
        check(freshResponse(10_000, 9_000, 2_000))
        check(!freshResponse(10_000, 9_000, 1_000))
        check(!freshResponse(10_000, 9_000, 2_000, 9_001))
        check(!freshResponse(8_000, 9_000, 2_000))
        check(rateKind(403, "48", null, "Resource not accessible") == null)
        check(rateKind(403, "0", null, "API rate limit exceeded") == RateKind.PRIMARY)
        check(rateKind(403, "48", null, "You have exceeded a secondary rate limit") == RateKind.SECONDARY)
        check(rateKind(403, "48", "60", "") == RateKind.SECONDARY)
        check(rateKind(429, "48", null, "") == RateKind.SECONDARY)
        check(rateKind(404, "48", null, "") == null)
        check(rateDelay(RateKind.PRIMARY, 1_000, null, "61", 60_000) == 60_000L)
        check(rateDelay(RateKind.SECONDARY, 1_000, "30", null, 60_000) == 30_000L)
        check(rateDelay(RateKind.SECONDARY, 1_000, null, null, 120_000) == 120_000L)
    }

    @Test fun persistentCacheAndLru() {
        val cacheDir = Files.createTempDirectory("bakasu-cache-test").toFile()
        try {
            val r = ActionsResponse("payload", "etag", 1000, 200, true)
            val cache = ActionsApiCache(cacheDir, maxEntries = 2)
            cache.put("run/1#attempt=1", r)
            check(ActionsApiCache(cacheDir, maxEntries = 2).get("run/1#attempt=1") == r)
            check(cache.get("run/1#attempt=2") == null)
            cache.put("run/2", r)
            check(cache.get("run/1#attempt=1") == r)
            cache.put("run/3", r)
            check(cache.get("run/2") == null && cache.get("run/1#attempt=1") == r)
            val missing = ActionsResponse("", null, 2000, 404, false)
            cache.put("conflict", missing)
            check(ActionsApiCache(cacheDir).get("conflict") == missing)
            val bounded = ActionsApiCache(File(cacheDir, "bytes"), maxBytes = 200)
            bounded.put("one", r.copy(value = "a".repeat(100)))
            bounded.put("two", r.copy(value = "b".repeat(100)))
            check(bounded.get("one") == null && bounded.get("two") != null)
            check(File(cacheDir, "bytes").listFiles()!!.sumOf { it.length() } <= 200)
            check(cache.get("conflict") == missing)
            File(cacheDir, "corruption").mkdirs()
            val corruptDir = File(cacheDir, "corruption")
            val corrupt = ActionsApiCache(corruptDir)
            corrupt.put("bad", r)
            corruptDir.listFiles()!!.single().writeText("broken")
            check(corrupt.get("bad") == null)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test fun replacesCompletedFile() {
        val dir = Files.createTempDirectory("bakasu-move-test").toFile()
        try {
            val from = File(dir, "temporary").apply { writeText("new") }
            val to = File(dir, "destination").apply { writeText("old") }
            moveReplacing(from, to)
            check(to.readText() == "new" && !from.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun orderingAndWildcardMatching() {
        check(glob("module-*-?.zip", "module-release-1.zip"))
        check(!glob("module-*.zip", "other.zip"))
        check(glob("a[1].zip", "a[1].zip"))
        check(glob("?.zip", "😀.zip"))
        check(!glob("*", "a\nb"))
        check(!glob("*a*a*a*a*a*a*a*a*a*a*b", "a".repeat(1000)))
        check(validCreatedAt("2026-01-01T00:00:00Z") == "2026-01-01T00:00:00Z")
        check(validCreatedAt("invalid") == null)
    }

    @Test fun archiveVerificationAndSelection() {
        val dir = Files.createTempDirectory("bakasu-actions-tests").toFile()
        try {
            val module = File(dir, "module.zip")
            val props = "id=example\nname=Example\nversion=1.5\nversionCode=150\n".toByteArray()
            zip(module, "module.prop" to props, "service.sh" to "#!/system/bin/sh\n".toByteArray())
            check(ActionsArchive.inspect(module) == ModuleProperties("example", "1.5", 150))
            check(ActionsArchive.selectVerified(module, dir, "example", "").file == module)
            val outer = File(dir, "outer.zip")
            val bom = File(dir, "bom.zip")
            zip(bom, "module.prop" to ("\uFEFF" + String(props)).toByteArray())
            check(ActionsArchive.selectVerified(bom, dir, "example", "").properties.code == 150)
            val mismatched = File(dir, "mismatch.zip")
            val bytes = module.readBytes()
            // First local entry name (offset 30); leave central directory unchanged.
            "notmod.prop".toByteArray().copyInto(bytes, 30)
            mismatched.writeBytes(bytes)
            check(ActionsArchive.inspect(mismatched)?.id == "example")
            check(runCatching { ActionsArchive.selectVerified(mismatched, dir, "example", "") }.isFailure)
            zip(bom, "module.prop" to "id=example\nid:other\nversion=1.5\nversionCode=150\n".toByteArray())
            check(runCatching { ActionsArchive.inspect(bom) }.isFailure)
            zip(outer, "dist/example-release.zip" to module.readBytes())
            val selected = ActionsArchive.selectVerified(outer, dir, "example", "*-release.zip")
            check(sha256(selected.file) == sha256(module))
            val intermediate = File(dir, "intermediate.zip")
            zip(intermediate, "dist/module.zip" to module.readBytes())
            zip(outer, "build.zip" to intermediate.readBytes())
            check(sha256(ActionsArchive.selectVerified(outer, dir, "example", "module.zip").file) == sha256(module))
            check(runCatching { ActionsArchive.selectVerified(outer, dir, "wrong", "") }.isFailure)
            zip(outer, "a.zip" to module.readBytes(), "b.zip" to module.readBytes())
            check(runCatching { ActionsArchive.selectVerified(outer, dir, "example", "") }.isFailure)
            check(sha256(ActionsArchive.selectVerified(outer, dir, "example", "b.zip").file) == sha256(module))
            zip(outer, "../module.zip" to module.readBytes())
            check(runCatching { ActionsArchive.selectVerified(outer, dir, "example", "") }.isFailure)
            zip(outer, "module.prop" to "id=example\nversion=1.5\nversionCode=invalid\n".toByteArray())
            check(runCatching { ActionsArchive.inspect(outer) }.isFailure)
            zip(outer, "module.prop" to "id=example\nid=other\nversion=1.5\nversionCode=150\n".toByteArray())
            check(runCatching { ActionsArchive.inspect(outer) }.isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }
}
