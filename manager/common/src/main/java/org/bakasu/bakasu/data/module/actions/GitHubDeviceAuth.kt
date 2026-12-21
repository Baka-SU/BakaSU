package org.bakasu.bakasu.data.module.actions

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.CacheControl
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsFailure
import org.bakasu.bakasu.domain.model.requireActions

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

internal class GitHubReauthRequired : ActionsFailure(R.string.actions_reauth)

internal data class GitHubCredential(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtMs: Long? = null,
    val clientId: String? = null,
    val isDeviceAuth: Boolean = false,
) {
    fun isExpiringSoon(nowMs: Long): Boolean = refreshToken != null && expiresAtMs != null && nowMs >= expiresAtMs - REFRESH_LEAD_MS

    fun serialize(): String = buildJsonObject {
        put("v", 1)
        put("access", accessToken)
        refreshToken?.let { put("refresh", it) }
        expiresAtMs?.let { put("expiresAt", it) }
        clientId?.let { put("clientId", it) }
        if (isDeviceAuth) put("device", true)
    }.toString()

    override fun toString(): String = "GitHubCredential(isDeviceAuth=$isDeviceAuth, hasRefresh=${refreshToken != null}, expiresAtMs=$expiresAtMs)"

    companion object {
        fun parse(raw: String): GitHubCredential {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) {
                return GitHubCredential(accessToken = trimmed)
            }
            val json = parseObject(trimmed)
            val access = json.text("access").trim()
            requireActions(access.isNotEmpty(), R.string.actions_token_read_error)
            val refresh = json.text("refresh").trim().takeIf { it.isNotEmpty() }
            val expiresAt = (json["expiresAt"] as? JsonPrimitive)?.longOrNull
            val clientId = json.text("clientId").trim().takeIf { it.isNotEmpty() }
            return GitHubCredential(
                accessToken = access,
                refreshToken = refresh,
                expiresAtMs = expiresAt,
                clientId = clientId,
                isDeviceAuth = (json["device"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
        }
    }
}

internal class GitHubDeviceAuth(
    httpClient: OkHttpClient,
    private val baseUrl: HttpUrl = "https://github.com/".toHttpUrl(),
    private val delayMs: suspend (Long) -> Unit = { delay(it.milliseconds) },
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

    private suspend fun postForm(path: String, body: FormBody): JsonObject {
        val url = baseUrl.newBuilder().addPathSegments(path).build()
        val req = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .post(body)
            .build()
        return try {
            http.executeCancellable(req) { response ->
                val out = ByteArrayOutputStream()
                response.body.byteStream().use { copyLimited(it, out, MAX_AUTH_RESPONSE_BYTES) }
                val raw = out.toString("UTF-8")
                if (!response.isSuccessful) {
                    val detail = runCatching {
                        val err = parseObject(raw)
                        err.text("error_description").ifBlank { err.text("error") }
                    }.getOrDefault("")
                    if (detail.isNotBlank()) {
                        throw ActionsFailure(R.string.actions_auth_detail, "HTTP ${response.code}, $detail")
                    }
                    throw HttpError(response.code, url.host)
                }
                if (raw.isBlank()) {
                    throw ActionsFailure(R.string.actions_invalid_response)
                }
                parseObject(raw)
            }
        } catch (e: IOException) {
            throw ActionsFailure(R.string.actions_network, url.host, cause = e)
        }
    }

    private fun parseTokenResponse(json: JsonObject, clientId: String): GitHubCredential? {
        val access = json.text("access_token").trim()
        if (access.isEmpty()) return null
        val tokenType = json.text("token_type").trim()
        requireActions(tokenType.isEmpty() || tokenType.equals("bearer", ignoreCase = true), R.string.actions_invalid_response)
        val refresh = json.text("refresh_token").trim().takeIf { it.isNotEmpty() }
        val expiresIn = json.number("expires_in").takeIf { it > 0L }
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
        requireActions(id.isNotEmpty(), R.string.actions_auth_unavailable)
        val body = FormBody.Builder()
            .add("client_id", id)
            .build()
        val json = postForm("login/device/code", body)
        val errorCode = json.text("error")
        if (errorCode.isNotBlank()) {
            throw ActionsFailure(R.string.actions_auth_detail, json.text("error_description").ifBlank { errorCode })
        }
        val deviceCode = json.text("device_code")
        val userCode = json.text("user_code")
        val verificationUri = json.text("verification_uri")
        val parsedUri = verificationUri.toHttpUrlOrNull()
        requireActions(deviceCode.isNotBlank() && userCode.isNotBlank(), R.string.actions_invalid_response)
        requireActions(
            parsedUri != null &&
                parsedUri.isHttps &&
                parsedUri.host.equals("github.com", ignoreCase = true) &&
                parsedUri.port == 443,
            R.string.actions_invalid_url,
        )
        val expiresIn = json.integer("expires_in", 900).coerceIn(60, 3600)
        return DeviceCodePrompt(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = parsedUri.toString(),
            expiresInSeconds = expiresIn,
            intervalSeconds = json.integer("interval", 5).coerceAtLeast(5),
            expiresAtNanos = nowNanos() + TimeUnit.SECONDS.toNanos(expiresIn.toLong()),
        )
    }

    suspend fun pollToken(clientId: String, prompt: DeviceCodePrompt): GitHubCredential {
        val id = clientId.trim()
        requireActions(id.isNotEmpty(), R.string.actions_auth_unavailable)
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
                postForm("login/oauth/access_token", body).also {
                    transientErrors = 0
                }
            } catch (e: IllegalStateException) {
                if (generateSequence<Throwable>(e) { it.cause }.any { it is IOException } && ++transientErrors < MAX_TRANSIENT_POLL_ERRORS) {
                    continue
                }
                throw e
            }
            parseTokenResponse(json, id)?.let { return it }
            when (val err = json.text("error")) {
                "authorization_pending" -> continue

                "slow_down" -> {
                    val nextInterval = json.integer("interval", intervalSeconds + 5)
                    intervalSeconds = nextInterval.coerceAtLeast(intervalSeconds + 5)
                }

                "expired_token" -> throw ActionsFailure(R.string.actions_code_expired)

                "access_denied" -> throw ActionsFailure(R.string.actions_auth_canceled)

                else -> throw ActionsFailure(R.string.actions_auth_detail, json.text("error_description").ifBlank { err.ifBlank { "OAuth" } })
            }
        }
        throw ActionsFailure(R.string.actions_auth_timeout)
    }

    suspend fun refreshToken(credential: GitHubCredential): GitHubCredential {
        val id = credential.clientId?.trim().orEmpty()
        val refresh = credential.refreshToken?.trim().orEmpty()
        if (id.isEmpty() || refresh.isEmpty()) {
            throw GitHubReauthRequired()
        }
        val body = FormBody.Builder()
            .add("client_id", id)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .build()
        val json = postForm("login/oauth/access_token", body)
        parseTokenResponse(json, id)?.let { return it }
        when (json.text("error")) {
            "bad_refresh_token", "invalid_grant", "expired_token", "incorrect_client_credentials" -> {
                throw GitHubReauthRequired()
            }

            else -> throw ActionsFailure(R.string.actions_refresh_failed)
        }
    }
}
