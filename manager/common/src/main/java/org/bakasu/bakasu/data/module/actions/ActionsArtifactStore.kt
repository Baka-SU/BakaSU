package org.bakasu.bakasu.data.module.actions

import android.app.Application
import android.net.Uri
import android.util.Log
import java.io.File
import java.util.UUID
import java.util.zip.ZipException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsFailure
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.requireActions

@Serializable
internal data class StoredBuild(
    val id: String,
    val hash: String,
    val code: Int,
    val version: String,
    val artifact: ActionsArtifact,
    val origin: String,
)

internal class ActionsArtifactStore(
    private val app: Application,
    private val api: GitHubActionsApi,
    private val source: (String) -> ActionsSource,
    private val saveBaseline: (String, String?) -> Unit,
) {
    private val work get() = File(app.filesDir, "actions-module-downloads")
    private val downloadGate = Mutex()
    private val preparedCache by lazy { PreparedArtifactCache(work) }
    private var cleanedTemporary = false

    private data class Download(val origin: String, val hash: String)
    private suspend fun download(session: GitHubActionsApi.Session, a: ActionsArtifact, destination: File): Download {
        val official = url(a.source.repo, "actions", "artifacts", a.id.toString(), "zip")
        val nightly = "https://nightly.link/${a.source.repo}/actions/artifacts/${a.id}.zip".toHttpUrl()
        var downloadedHash = ""
        suspend fun fetch(start: HttpUrl, auth: Boolean) {
            var u = start
            repeat(6) { step ->
                session.ensureCurrent()
                requireActions(u.isHttps && u.username.isEmpty() && u.password.isEmpty(), R.string.actions_redirect)
                val target = u
                val next = session.downloadResponse(target, auth && step == 0) { response ->
                    if (response.code in setOf(301, 302, 303, 307, 308)) {
                        target.resolve(response.header("Location") ?: throw ActionsFailure(R.string.actions_redirect)) ?: throw ActionsFailure(R.string.actions_redirect)
                    } else {
                        if (!response.isSuccessful) {
                            throw HttpError(response.code, target.host)
                        }
                        val body = response.body
                        if (body.contentLength() > MAX_ARCHIVE) throw ActionsFailure(R.string.actions_size_limit)
                        val hash = java.security.MessageDigest.getInstance("SHA-256")
                        body.byteStream().use { input -> java.security.DigestOutputStream(destination.outputStream(), hash).use { copyLimited(input, it, MAX_ARCHIVE) } }
                        downloadedHash = hash.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                        null
                    }
                }
                if (next == null) return
                u = next
            }
            throw ActionsFailure(R.string.actions_redirect_limit)
        }
        val attempt = ArtifactDownloadAttempt()
        suspend fun downloadOnce(): String {
            attempt.usedNightly = false
            attempt.githubFailure = null
            val fallback = a.publicRepo && a.source.fallback
            if (session.credential == null) {
                requireActions(fallback, R.string.actions_download_auth)
                attempt.usedNightly = true
                fetch(nightly, false)
                return "nightly.link"
            }
            try {
                fetch(official, true)
                return "GitHub"
            } catch (e: HttpError) {
                if (!fallback || e.code !in setOf(401, 403, 404, 429)) throw e
                attempt.githubFailure = e
            } catch (e: RateLimited) {
                if (!fallback) throw e
                attempt.githubFailure = e
            }
            destination.delete()
            attempt.usedNightly = true
            fetch(nightly, false)
            return "nightly.link"
        }
        val origin = attempt.run(
            download = { downloadOnce() },
            revalidate = {
                // Revalidate once; never silently substitute a different artifact.
                val matches = ActionsUpdateFinder(session).artifactList(a.source, a.runId, a.attempt, force = true)
                    .filter { activeArtifact(it) && glob(a.source.artifact, it.requiredText("name")) }
                matches.size == 1 && matches.single().requiredLong("id") == a.id &&
                    matches.single().requiredText("name") == a.name && digest(matches.single()) == a.digest
            },
            beforeRetry = { destination.delete() },
        )
        session.ensureCurrent()
        if (a.digest.isNotBlank() && (!a.digest.startsWith("sha256:") || !downloadedHash.equals(a.digest.substringAfter(':'), true))) {
            throw ActionsFailure(R.string.actions_digest_mismatch)
        }
        return Download(origin, downloadedHash)
    }

    private fun stem(id: String, a: ActionsArtifact) = "$id-${a.id}"
    private fun metadata(file: File) = preparedCache.metadata(file)
    private fun readMetadata(file: File): StoredBuild? = runCatching { actionsJson.decodeFromString<StoredBuild>(metadata(file).readText()) }.getOrNull()
    private fun cleanupTemporary() {
        if (!cleanedTemporary) {
            work.listFiles()?.filter { it.isDirectory && it.name.startsWith("tmp-") }?.forEach { it.deleteRecursively() }
            cleanedTemporary = true
        }
    }

    suspend fun prepare(module: InstalledModule, a: ActionsArtifact): ActionsUpdates.Prepared = downloadGate.withLock {
        val id = module.id
        require(id.matches(Regex("[a-zA-Z][a-zA-Z0-9._-]*")))
        requireActions(source(id) == a.source && !module.remove && !module.update, R.string.actions_state_changed)
        val session = api.session()
        requireActions(work.isDirectory || work.mkdirs(), R.string.actions_download_storage)
        cleanupTemporary()
        preparedCache.cleanupExpired()
        preparedCache.trim()
        // Immutable staging filenames bind an already-confirmed URI to its exact bytes.
        val prefix = stem(id, a) + "-"
        val cached = work.listFiles()?.firstNotNullOfOrNull { file ->
            if (!file.isFile || file.extension != "zip" || !file.name.startsWith(prefix) || !preparedCache.isReusable(file)) return@firstNotNullOfOrNull null
            val saved = readMetadata(file) ?: return@firstNotNullOfOrNull null
            val origin = saved.origin
            if (origin !in setOf("GitHub", "nightly.link") || saved.artifact != a) return@firstNotNullOfOrNull null
            if (session.credential != null && origin == "nightly.link" && a.digest.isBlank()) return@firstNotNullOfOrNull null
            if (saved.hash != sha256(file)) return@firstNotNullOfOrNull null
            val props = runCatching { ActionsArchive.inspect(file) }.getOrNull() ?: return@firstNotNullOfOrNull null
            if (props.id != id || props.code != saved.code || props.version != saved.version) return@firstNotNullOfOrNull null
            ActionsUpdates.Prepared(Uri.fromFile(file), props.version, props.code, origin)
        }
        if (cached != null) {
            session.ensureCurrent()
            requireActions(source(id) == a.source, R.string.actions_state_changed)
            val prepared = requireVersion(module, cached)
            preparedCache.protect(checkNotNull(localFile(prepared.uri)))
            preparedCache.trim()
            return@withLock prepared
        }
        val temp = File(work, "tmp-${UUID.randomUUID()}").apply { requireActions(mkdir(), R.string.actions_download_storage) }
        try {
            val outer = File(temp, "outer.zip")
            val downloaded = download(session, a, outer)
            val origin = downloaded.origin
            val selected = try {
                ActionsArchive.selectVerified(outer, temp, id, a.source.inner)
            } catch (e: ZipException) {
                throw ActionsFailure(R.string.actions_invalid_zip, cause = e)
            } catch (e: IllegalArgumentException) {
                throw ActionsFailure(R.string.actions_invalid_zip, cause = e)
            } catch (e: java.io.EOFException) {
                throw ActionsFailure(R.string.actions_invalid_zip, cause = e)
            }
            val props = selected.properties
            val prepared = requireVersion(module, ActionsUpdates.Prepared(Uri.fromFile(selected.file), props.version, props.code, origin))
            session.ensureCurrent()
            requireActions(source(id) == a.source, R.string.actions_state_changed)
            // Temp and final files share the same filesystem. Hash once, then rename atomically instead of copying.
            val hash = if (selected.file == outer) downloaded.hash else sha256(selected.file)
            val file = File(work, "$prefix$hash-${UUID.randomUUID()}.zip")
            val meta = StoredBuild(id, hash, props.code, props.version, a, origin)
            val metaTemp = File(temp, "selected.json").apply { writeText(actionsJson.encodeToString(meta)) }
            moveReplacing(selected.file, file)
            moveReplacing(metaTemp, metadata(file))
            preparedCache.protect(file)
            preparedCache.trim()
            prepared.copy(uri = Uri.fromFile(file))
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun requireVersion(module: InstalledModule, prepared: ActionsUpdates.Prepared): ActionsUpdates.Prepared {
        if (prepared.code < module.versionCode) {
            throw ActionsFailure(R.string.actions_downgrade, prepared.code, module.versionCode)
        }
        return prepared
    }

    private fun localFile(uri: Uri): File? = if (uri.scheme == "file") {
        uri.path?.let { File(it).canonicalFile }
            ?.takeIf { it.parentFile == work.canonicalFile && it.extension == "zip" }
    } else {
        null
    }

    private fun requiredMetadata(file: File): StoredBuild = readMetadata(file)
        ?: throw ActionsFailure(R.string.actions_prepared_missing)

    // Cache cleanup must never change the outcome of confirmation or installation.
    fun releasePrepared(uri: Uri) {
        try {
            localFile(uri)?.let(preparedCache::release)
        } catch (_: Exception) {
            Log.w("ActionsUpdate", "Unable to release prepared artifact")
        }
    }

    // Called immediately before flashing, including restored navigation state.
    fun verifyForFlash(uri: Uri, listModules: () -> String) {
        val file = localFile(uri) ?: return
        preparedCache.protect(file)
        val meta = requiredMetadata(file)
        val a = meta.artifact
        val id = meta.id
        requireActions(file.isFile && source(id) == a.source && sha256(file) == meta.hash, R.string.actions_prepared_missing)
        val props = ActionsArchive.inspect(file) ?: throw ActionsFailure(R.string.actions_invalid_prop)
        requireActions(props.id == id && props.code == meta.code && props.version == meta.version, R.string.actions_metadata_changed)
        val installed = actionsJson.parseToJsonElement(listModules()).jsonArray.map { it.jsonObject }.singleOrNull { it.text("id") == id } ?: throw ActionsFailure(R.string.actions_module_missing)
        val currentCode = installed.text("versionCode").toIntOrNull() ?: throw ActionsFailure(R.string.actions_version_unknown)
        fun flag(name: String) = installed.text(name).equals("true", true) || installed.text(name) == "1"
        requireActions(!flag("remove") && !flag("update") && props.code >= currentCode, R.string.actions_module_changed)
    }

    fun recordFlash(uri: Uri, moduleId: String?) {
        val file = localFile(uri)
        if (file == null) {
            if (moduleId != null) saveBaseline(moduleId, null)
            return
        }
        val meta = requiredMetadata(file)
        saveBaseline(meta.id, actionsJson.encodeToString(meta))
    }
}
