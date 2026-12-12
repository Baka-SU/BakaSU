package org.bakasu.bakasu.data.module.actions

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import okhttp3.CacheControl
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

private const val MAX_AUTH_RESPONSE_BYTES = 64L * 1024
private const val REFRESH_LEAD_MS = 120_000L
private const val MAX_TRANSIENT_POLL_ERRORS = 6

data class DeviceCodePrompt(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
    val expiresAtNanos: Long? = null,
) {
    override fun toString(): String = "DeviceCodePrompt(verificationUri=$verificationUri, expiresInSeconds=$expiresInSeconds, intervalSeconds=$intervalSeconds)"
}

internal class GitHubReauthRequired(message: String) : IllegalStateException(message)

internal data class GitHubCredential(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtMs: Long? = null,
    val clientId: String? = null,
    val isDeviceAuth: Boolean = false,
) {
    fun isExpiringSoon(nowMs: Long): Boolean = refreshToken != null && expiresAtMs != null && nowMs >= expiresAtMs - REFRESH_LEAD_MS

    fun serialize(): String = JSONObject()
        .put("v", 1)
        .put("access", accessToken)
        .apply {
            refreshToken?.let { put("refresh", it) }
            expiresAtMs?.let { put("expiresAt", it) }
            clientId?.let { put("clientId", it) }
            if (isDeviceAuth) put("device", true)
        }
        .toString()

    override fun toString(): String = "GitHubCredential(isDeviceAuth=$isDeviceAuth, hasRefresh=${refreshToken != null}, expiresAtMs=$expiresAtMs)"

    companion object {
        fun parse(raw: String): GitHubCredential {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) {
                return GitHubCredential(accessToken = trimmed)
            }
            val json = JSONObject(trimmed)
            val access = json.optString("access").trim()
            require(access.isNotEmpty()) { "GitHub token storage is invalid; re-enter or remove it in Settings" }
            val refresh = json.optString("refresh").trim().takeIf { it.isNotEmpty() }
            val expiresAt = if (json.has("expiresAt") && !json.isNull("expiresAt")) json.optLong("expiresAt") else null
            val clientId = json.optString("clientId").trim().takeIf { it.isNotEmpty() }
            return GitHubCredential(
                accessToken = access,
                refreshToken = refresh,
                expiresAtMs = expiresAt,
                clientId = clientId,
                isDeviceAuth = json.optBoolean("device", false),
            )
        }
    }
}

internal class GitHubDeviceAuth(
    httpClient: OkHttpClient,
    private val baseUrl: HttpUrl = "https://github.com/".toHttpUrl(),
    private val delayMs: suspend (Long) -> Unit = { delay(it) },
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val nowNanos: () -> Long = System::nanoTime,
) {
    private val http = httpClient.newBuilder()
        .cache(null)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    private suspend fun postForm(path: String, body: FormBody, operation: String): JSONObject {
        val url = baseUrl.newBuilder().addPathSegments(path).build()
        val req = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .header("User-Agent", "BakaSU")
            .post(body)
            .build()
        return try {
            http.executeCancellable(req) { response ->
                val out = ByteArrayOutputStream()
                response.body?.byteStream()?.use { copyLimited(it, out, MAX_AUTH_RESPONSE_BYTES) }
                val raw = out.toString("UTF-8")
                if (!response.isSuccessful) {
                    val detail = runCatching {
                        val err = JSONObject(raw)
                        err.optString("error_description").ifBlank { err.optString("error") }
                    }.getOrDefault("")
                    if (detail.isNotBlank()) {
                        error("$operation failed (${response.code}): $detail")
                    }
                    throw HttpError(response.code, operation)
                }
                if (raw.isBlank()) {
                    error("$operation: empty response")
                }
                JSONObject(raw)
            }
        } catch (e: IOException) {
            throw IllegalStateException("$operation: network or response read failed", e)
        }
    }

    private fun parseTokenResponse(json: JSONObject, clientId: String): GitHubCredential? {
        val access = json.optString("access_token").trim()
        if (access.isEmpty()) return null
        val tokenType = json.optString("token_type").trim()
        require(tokenType.isEmpty() || tokenType.equals("bearer", ignoreCase = true)) {
            "GitHub returned an unsupported token type"
        }
        val refresh = json.optString("refresh_token").trim().takeIf { it.isNotEmpty() }
        val expiresIn = json.optLong("expires_in", 0L).takeIf { it > 0L }
        val expiresAt = expiresIn?.let { nowMs() + it * 1000L }
        return GitHubCredential(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMs = expiresAt,
            clientId = clientId,
            isDeviceAuth = true,
        )
    }

    suspend fun requestCode(clientId: String): DeviceCodePrompt {
        val id = clientId.trim()
        require(id.isNotEmpty()) { "GitHub sign-in is not configured in this build" }
        val body = FormBody.Builder()
            .add("client_id", id)
            .build()
        val json = postForm("login/device/code", body, "GitHub device code")
        val errorCode = json.optString("error")
        if (errorCode.isNotBlank()) {
            error(json.optString("error_description").ifBlank { errorCode })
        }
        val deviceCode = json.optString("device_code")
        val userCode = json.optString("user_code")
        val verificationUri = json.optString("verification_uri")
        val parsedUri = verificationUri.toHttpUrlOrNull()
        require(deviceCode.isNotBlank() && userCode.isNotBlank()) {
            "GitHub returned an incomplete device sign-in response"
        }
        require(
            parsedUri != null &&
                parsedUri.isHttps &&
                parsedUri.host.equals("github.com", ignoreCase = true) &&
                parsedUri.port == 443,
        ) {
            "GitHub returned an invalid verification URL"
        }
        val expiresIn = json.optInt("expires_in", 900).coerceIn(60, 3600)
        return DeviceCodePrompt(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = parsedUri.toString(),
            expiresInSeconds = expiresIn,
            intervalSeconds = json.optInt("interval", 5).coerceAtLeast(5),
            expiresAtNanos = nowNanos() + TimeUnit.SECONDS.toNanos(expiresIn.toLong()),
        )
    }

    suspend fun pollToken(clientId: String, prompt: DeviceCodePrompt): GitHubCredential {
        val id = clientId.trim()
        require(id.isNotEmpty()) { "GitHub sign-in is not configured in this build" }
        val deadlineNanos = prompt.expiresAtNanos ?: (nowNanos() + TimeUnit.SECONDS.toNanos(prompt.expiresInSeconds.toLong()))
        var intervalSeconds = prompt.intervalSeconds.coerceAtLeast(5)
        var transientErrors = 0
        while (true) {
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - nowNanos())
            if (remainingMs <= 0L) break
            val waitMs = (intervalSeconds + transientErrors * 5L) * 1000L
            delayMs(minOf(waitMs, remainingMs))
            if (waitMs > remainingMs || nowNanos() >= deadlineNanos) break
            val body = FormBody.Builder()
                .add("client_id", id)
                .add("device_code", prompt.deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .build()
            val json = try {
                postForm("login/oauth/access_token", body, "GitHub sign-in").also {
                    transientErrors = 0
                }
            } catch (e: IllegalStateException) {
                if (generateSequence<Throwable>(e) { it.cause }.any { it is IOException } && ++transientErrors < MAX_TRANSIENT_POLL_ERRORS) {
                    continue
                }
                throw e
            }
            parseTokenResponse(json, id)?.let { return it }
            when (val err = json.optString("error")) {
                "authorization_pending" -> continue

                "slow_down" -> {
                    val nextInterval = json.optInt("interval", intervalSeconds + 5)
                    intervalSeconds = nextInterval.coerceAtLeast(intervalSeconds + 5)
                }

                "expired_token" -> error("GitHub sign-in code expired; try again")

                "access_denied" -> error("GitHub sign-in was canceled")

                else -> error(json.optString("error_description").ifBlank { err.ifBlank { "GitHub sign-in failed" } })
            }
        }
        error("GitHub sign-in timed out; try again")
    }

    suspend fun refreshToken(credential: GitHubCredential): GitHubCredential {
        val id = credential.clientId?.trim().orEmpty()
        val refresh = credential.refreshToken?.trim().orEmpty()
        if (id.isEmpty() || refresh.isEmpty()) {
            throw GitHubReauthRequired("GitHub sign-in expired; sign in again in Settings")
        }
        val body = FormBody.Builder()
            .add("client_id", id)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .build()
        val json = postForm("login/oauth/access_token", body, "GitHub token refresh")
        parseTokenResponse(json, id)?.let { return it }
        when (val err = json.optString("error")) {
            "bad_refresh_token", "invalid_grant", "expired_token", "incorrect_client_credentials" -> {
                throw GitHubReauthRequired("GitHub sign-in expired; sign in again in Settings")
            }

            else -> error(json.optString("error_description").ifBlank { err.ifBlank { "GitHub token refresh failed" } })
        }
    }
}
