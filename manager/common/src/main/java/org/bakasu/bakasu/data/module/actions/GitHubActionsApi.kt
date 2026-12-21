package org.bakasu.bakasu.data.module.actions

import android.app.Application
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.network.HttpClientProvider
import org.bakasu.bakasu.domain.model.ActionsFailure
import org.bakasu.bakasu.domain.model.requireActions

internal fun url(repo: String, vararg path: String): HttpUrl = "https://api.github.com/".toHttpUrl().newBuilder()
    .addPathSegment("repos").apply {
        repo.split('/').forEach { addPathSegment(it) }
        path.forEach { addPathSegment(it) }
    }.build()

internal class RateLimited(kind: RateKind, retryAt: Instant) :
    ActionsFailure(
        if (kind == RateKind.PRIMARY) R.string.actions_rate_primary else R.string.actions_rate_secondary,
        retryAt.toString(),
    )

internal class HttpError(val code: Int, operation: String) :
    ActionsFailure(
        when (code) {
            401 -> R.string.actions_http_auth
            403 -> R.string.actions_http_forbidden
            404 -> R.string.actions_http_missing
            410 -> R.string.actions_http_gone
            in 500..599 -> R.string.actions_http_server
            else -> R.string.actions_http_error
        },
        operation,
        code,
    )

internal suspend fun <T> OkHttpClient.executeCancellable(req: Request, read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    val call = newCall(req)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
        override fun onResponse(call: Call, response: Response) {
            try {
                val result = response.use(read)
                if (continuation.isActive) continuation.resume(result)
            } catch (e: Throwable) {
                // Complete the continuation even if the reader throws an Error.
                // Errors are propagated, not converted into ordinary download failures.
                if (continuation.isActive) {
                    continuation.resumeWithException(e)
                } else if (e is Error) {
                    throw e
                }
            }
        }
    })
}

// Narrow transport contract for deterministic finder tests without an Android Keystore.
internal interface ActionsMetadataApi {
    suspend fun response(
        u: HttpUrl,
        expected404: Boolean = false,
        attempt: Int? = null,
        tagLookup: Boolean = false,
        force: Boolean = false,
        beforeRequest: (() -> Unit)? = null,
    ): ActionsResponse
    suspend fun invalidate(u: HttpUrl, attempt: Int? = null)
    fun ensureCurrent()
}

internal class GitHubActionsApi(private val app: Application, private val upstream: HttpClientProvider) {
    private val prefs by lazy { app.getSharedPreferences("actions_module_updates", 0) }
    private val tokenFile get() = File(app.noBackupFilesDir, "actions-token")
    private val cacheRoot get() = File(app.noBackupFilesDir, "actions-api-cache")
    private val http get() = upstream.current().newBuilder().cache(null).followRedirects(false).followSslRedirects(false)
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val metadataHttp get() = http.newBuilder().callTimeout(80, TimeUnit.SECONDS).build()
    private val deviceAuth get() = GitHubDeviceAuth(upstream.current())
    private val stateGate = Mutex()
    private val networkGate = Mutex()
    private var state: Session? = null

    @Volatile private var generation = 0L

    @Volatile private var refreshBefore = 0L
    private fun key(): SecretKey {
        val alias = "bakasu-actions-token-v1"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun encrypted(raw: String): String = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, key())
        Base64.encodeToString(iv + doFinal(raw.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(raw: String): String = try {
        val bytes = Base64.decode(raw, Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        throw ActionsFailure(R.string.actions_token_read_error, cause = e)
    }

    private fun storeToken(raw: String) {
        tokenFile.parentFile?.mkdirs()
        val temp = File(tokenFile.parentFile, "actions-token.tmp")
        try {
            temp.writeText(raw)
            moveReplacing(temp, tokenFile)
        } finally {
            temp.delete()
        }
    }

    // An unreadable token is reported, not silently used.
    private fun loadToken(): Pair<String, String?> {
        if (tokenFile.isFile) {
            val raw = tokenFile.readText()
            val namespace = raw.substringBefore('\n')
            requireActions('\n' in raw && namespace.matches(Regex("[a-fA-F0-9-]{36}")), R.string.actions_token_read_error)
            return namespace to raw.substringAfter('\n', "").takeIf { it.isNotEmpty() }
        }
        return "anonymous" to null
    }

    private fun encryptReplacingKey(plaintext: String): String = try {
        encrypted(plaintext)
    } catch (e: java.security.GeneralSecurityException) {
        // The user is replacing an invalidated key, not recovering its previous ciphertext.
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            deleteEntry("bakasu-actions-token-v1")
        }
        encrypted(plaintext)
    }

    suspend fun hasToken(): Boolean = withContext(Dispatchers.IO) {
        stateGate.withLock {
            if (tokenFile.isFile) tokenFile.readText().let { '\n' !in it || it.substringAfter('\n').isNotEmpty() } else false
        }
    }

    suspend fun isDeviceAuth(): Boolean = withContext(Dispatchers.IO) {
        stateGate.withLock {
            val (_, raw) = loadToken()
            raw?.let { GitHubCredential.parse(decrypt(it)).isDeviceAuth } ?: false
        }
    }

    suspend fun setToken(value: String) = setCredential(
        value.trim().takeIf { it.isNotEmpty() }?.let { GitHubCredential(accessToken = it) },
    )

    suspend fun setCredential(credential: GitHubCredential?) = withContext(Dispatchers.IO) {
        stateGate.withLock {
            val raw = credential?.let { encryptReplacingKey(it.serialize()) }.orEmpty()
            // Credential and cache namespace are replaced atomically, including when removing a token.
            storeToken("${UUID.randomUUID()}\n$raw")
            generation++
            state = null
            refreshBefore = 0L
            prefs.edit().remove("cacheRefreshBefore").commit()
            cacheRoot.deleteRecursively()
        }
    }

    suspend fun refreshCache() = withContext(Dispatchers.IO) {
        stateGate.withLock {
            refreshBefore = System.currentTimeMillis()
            prefs.edit().putLong("cacheRefreshBefore", refreshBefore).apply()
        }
    }

    suspend fun session(): Session = withContext(Dispatchers.IO) {
        stateGate.withLock {
            state ?: run {
                val (namespace, raw) = loadToken()
                val auth = raw?.let { GitHubCredential.parse(decrypt(it)) }
                val dir = File(cacheRoot, namespace)
                cacheRoot.listFiles()?.filter { it != dir }?.forEach { it.deleteRecursively() }
                refreshBefore = maxOf(refreshBefore, prefs.getLong("cacheRefreshBefore", 0L))
                Session(generation, namespace, auth, ActionsApiCache(dir)).also { state = it }
            }
        }
    }

    inner class Session(
        private val version: Long,
        private val namespace: String,
        @Volatile private var auth: GitHubCredential?,
        private val cache: ActionsApiCache,
    ) : ActionsMetadataApi {
        val credential: String? get() = auth?.accessToken
        private val pending = java.util.concurrent.ConcurrentHashMap<String, ActionsResponse>()

        @Volatile private var blockedUntil = 0L

        @Volatile private var blockedKind = RateKind.PRIMARY
        private var backoff = MINUTE
        override fun ensureCurrent() {
            requireActions(generation == version, R.string.actions_token_changed)
        }

        // Callers hold networkGate, serializing refresh-token rotation across requests.
        private suspend fun ensureFreshToken(forceRefresh: Boolean = false): Boolean {
            val snapshot = auth ?: return false
            if (snapshot.refreshToken == null) return false
            if (!forceRefresh && !snapshot.isExpiringSoon(System.currentTimeMillis())) return false
            return withContext(NonCancellable) {
                ensureCurrent()
                val current = auth ?: return@withContext false
                if (current.refreshToken == null) return@withContext false
                if (!forceRefresh && !current.isExpiringSoon(System.currentTimeMillis())) return@withContext false
                val rotated = deviceAuth.refreshToken(current)
                stateGate.withLock {
                    ensureCurrent()
                    storeToken("$namespace\n${encrypted(rotated.serialize())}")
                    auth = rotated
                }
                true
            }
        }

        private fun request(u: HttpUrl, includeAuth: Boolean = true): Request.Builder = Request.Builder().url(u)
            .apply {
                if (u.host == "api.github.com") {
                    header("Accept", "application/vnd.github+json")
                    header("X-GitHub-Api-Version", "2022-11-28")
                    if (includeAuth) credential?.let { header("Authorization", "Bearer $it") }
                }
            }
        private fun rateError() = RateLimited(blockedKind, Instant.ofEpochMilli(blockedUntil))

        @Synchronized private fun limits(response: okhttp3.Response): Boolean {
            val kind = rateKind(
                response.code,
                response.header("X-RateLimit-Remaining"),
                response.header("Retry-After"),
                if (response.code == 403) runCatching { response.peekBody(64 * 1024L).string() }.getOrDefault("") else "",
            )
            if (kind != null) {
                val now = System.currentTimeMillis()
                val delay = rateDelay(kind, now, response.header("Retry-After"), response.header("X-RateLimit-Reset"), backoff)
                blockedUntil = maxOf(blockedUntil, now + delay.coerceAtMost(Long.MAX_VALUE - now))
                blockedKind = kind
                backoff = minOf(backoff * 2, 15 * MINUTE)
                return true
            }
            if (response.isSuccessful || response.code == 304) {
                backoff = MINUTE
                if (response.header("X-RateLimit-Remaining") == "0") {
                    val now = System.currentTimeMillis()
                    val reset = response.header("X-RateLimit-Reset")?.toLongOrNull()
                        ?.takeIf { it in 0..Long.MAX_VALUE / 1000 }?.times(1000)
                    if (reset != null && reset > now) {
                        blockedKind = RateKind.PRIMARY
                        blockedUntil = maxOf(blockedUntil, reset)
                    }
                }
            }
            return false
        }
        private fun isRunMetadata(path: List<String>) = path.lastOrNull() == "runs" ||
            (path.size == 3 && path.take(2) == listOf("actions", "runs"))

        private fun ttl(u: HttpUrl, response: ActionsResponse): Long {
            val path = u.pathSegments.drop(3)
            return when {
                response.status == 404 -> 15 * MINUTE
                path.isEmpty() || (path.size == 3 && path.take(2) == listOf("actions", "workflows")) -> 1440 * MINUTE
                isRunMetadata(path) -> 5 * MINUTE
                path.lastOrNull() == "artifacts" -> 60 * MINUTE
                else -> 15 * MINUTE
            }
        }

        private fun refreshable(u: HttpUrl, tagLookup: Boolean): Boolean {
            val path = u.pathSegments.drop(3)
            return tagLookup || isRunMetadata(path)
        }

        private fun cacheKey(u: HttpUrl, attempt: Int?) = u.toString() + (attempt?.let { "#attempt=$it" } ?: "")
        override suspend fun invalidate(u: HttpUrl, attempt: Int?) = stateGate.withLock {
            ensureCurrent()
            val k = cacheKey(u, attempt)
            pending.remove(k)
            cache.remove(k)
        }

        override suspend fun response(
            u: HttpUrl,
            expected404: Boolean,
            attempt: Int?,
            tagLookup: Boolean,
            force: Boolean,
            beforeRequest: (() -> Unit)?,
        ): ActionsResponse {
            val k = cacheKey(u, attempt)
            fun fresh(old: ActionsResponse?) = !force && old != null && (old.status != 404 || expected404) &&
                freshResponse(System.currentTimeMillis(), old.time, ttl(u, old), if (refreshable(u, tagLookup)) refreshBefore else 0L)
            stateGate.withLock {
                ensureCurrent()
                val old = pending[k] ?: cache.get(k)
                if (fresh(old)) return old!!
            }
            return networkGate.withLock {
                val old = stateGate.withLock {
                    ensureCurrent()
                    pending[k] ?: cache.get(k)
                }
                if (fresh(old)) return old!!
                if (System.currentTimeMillis() < blockedUntil) throw rateError()
                beforeRequest?.invoke()
                if (u.host == "api.github.com") ensureFreshToken(forceRefresh = false)
                val now = System.currentTimeMillis()
                val operation = u.host + u.encodedPath
                suspend fun executeOnce(): ActionsResponse? {
                    val req = request(u).apply { if (!force && old?.status == 200) old.etag?.let { header("If-None-Match", it) } }.build()
                    return try {
                        metadataHttp.executeCancellable(req) { r ->
                            if (limits(r)) throw rateError()
                            if (r.code == 401 && u.host == "api.github.com" && auth?.refreshToken != null) {
                                return@executeCancellable null
                            }
                            if (!force && r.code == 304 && old != null && old.status == 200) {
                                old.copy(
                                    time = now,
                                    etag = r.header("ETag") ?: old.etag,
                                    next = r.header("Link")?.let { hasNextPage(it) } ?: old.next,
                                )
                            } else if (r.code == 404 && expected404) {
                                ActionsResponse("", null, now, 404, false)
                            } else {
                                if (!r.isSuccessful) throw HttpError(r.code, operation)
                                val bytes = java.io.ByteArrayOutputStream()
                                r.body.byteStream().use { copyLimited(it, bytes, 8L * 1024 * 1024) }
                                ActionsResponse(bytes.toString("UTF-8"), r.header("ETag"), now, r.code, hasNextPage(r.header("Link")))
                            }
                        }
                    } catch (e: IOException) {
                        throw ActionsFailure(R.string.actions_network, operation, cause = e)
                    }
                }
                val result = executeOnce() ?: run {
                    ensureFreshToken(forceRefresh = true)
                    executeOnce() ?: throw HttpError(401, operation)
                }
                ensureCurrent()
                pending[k] = result
                result
            }.also { result ->
                try {
                    stateGate.withLock {
                        ensureCurrent()
                        if (pending[k] === result) cache.put(k, result)
                    }
                } finally {
                    pending.remove(k, result)
                }
            }
        }

        // API download request is serialized, but the redirected blob download is not.
        suspend fun <T> downloadResponse(u: HttpUrl, includeAuth: Boolean, read: (Response) -> T): T {
            ensureCurrent()
            return if (u.host == "api.github.com") {
                networkGate.withLock {
                    ensureCurrent()
                    if (System.currentTimeMillis() < blockedUntil) throw rateError()
                    if (includeAuth) ensureFreshToken(forceRefresh = false)
                    var retryAfterRefresh = false
                    val first = http.executeCancellable(request(u, includeAuth).build()) { r ->
                        if (limits(r)) throw rateError()
                        if (includeAuth && r.code == 401 && auth?.refreshToken != null) {
                            retryAfterRefresh = true
                            null
                        } else {
                            read(r)
                        }
                    }
                    if (!retryAfterRefresh) {
                        @Suppress("UNCHECKED_CAST")
                        first as T
                    } else {
                        ensureFreshToken(forceRefresh = true)
                        http.executeCancellable(request(u, includeAuth).build()) { r ->
                            if (limits(r)) throw rateError()
                            read(r)
                        }
                    }
                }
            } else {
                http.executeCancellable(request(u, includeAuth).build(), read)
            }
        }
    }
}
