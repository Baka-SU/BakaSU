package org.bakasu.bakasu.data.module.actions

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Test

class GitHubDeviceAuthTest {
    @Test
    fun requestCodeParsesPromptAndPostsClientId() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"device_code":"dev-123","user_code":"ABCD-1234","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}""",
                    ),
            )
            val auth = GitHubDeviceAuth(OkHttpClient(), baseUrl = server.url("/"), delayMs = {})
            val prompt = auth.requestCode("Iv23liTestClientId")
            check(prompt.deviceCode == "dev-123")
            check(prompt.userCode == "ABCD-1234")
            check(prompt.verificationUri == "https://github.com/login/device")
            check(prompt.expiresInSeconds == 900)
            check(prompt.intervalSeconds == 5)
            val req = server.takeRequest(2, TimeUnit.SECONDS)!!
            check(req.method == "POST")
            check(req.path == "/login/device/code")
            check(req.getHeader("Accept") == "application/json")
            check(req.getHeader("Cache-Control")?.contains("no-cache") == true)
            check(req.body.readUtf8() == "client_id=Iv23liTestClientId")
        }
    }

    @Test
    fun pollTokenHandlesPendingSlowDownTransientNetworkAndSuccess() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"error":"authorization_pending"}"""))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            server.enqueue(MockResponse().setBody("""{"error":"slow_down","interval":12}"""))
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"ghu_testtoken123","refresh_token":"ghr_refreshtoken456","expires_in":28800,"token_type":"bearer"}""",
                ),
            )
            val delays = mutableListOf<Long>()
            val auth = GitHubDeviceAuth(
                OkHttpClient(),
                baseUrl = server.url("/"),
                delayMs = { delays += it },
                nowMs = { 1_000_000L },
            )
            val prompt = DeviceCodePrompt(
                deviceCode = "dev-123",
                userCode = "ABCD-1234",
                verificationUri = "https://github.com/login/device",
                expiresInSeconds = 900,
                intervalSeconds = 5,
            )
            val cred = auth.pollToken("Iv23liTestClientId", prompt)
            check(cred.accessToken == "ghu_testtoken123")
            check(cred.refreshToken == "ghr_refreshtoken456")
            check(cred.expiresAtMs == 1_000_000L + 28_800_000L)
            check(cred.clientId == "Iv23liTestClientId")
            check(cred.isDeviceAuth)
            check(delays == listOf(5_000L, 5_000L, 10_000L, 12_000L))
        }
    }

    @Test
    fun pollTokenReportsAccessDeniedAndExpiredToken() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"error":"access_denied"}"""))
            server.enqueue(MockResponse().setBody("""{"error":"expired_token"}"""))
            val auth = GitHubDeviceAuth(OkHttpClient(), baseUrl = server.url("/"), delayMs = {})
            val prompt = DeviceCodePrompt(
                deviceCode = "dev-123",
                userCode = "ABCD-1234",
                verificationUri = "https://github.com/login/device",
                expiresInSeconds = 900,
                intervalSeconds = 5,
            )
            val denied = runCatching { auth.pollToken("Iv23liTestClientId", prompt) }.exceptionOrNull()
            check(denied?.message?.contains("canceled") == true)
            val expired = runCatching { auth.pollToken("Iv23liTestClientId", prompt) }.exceptionOrNull()
            check(expired?.message?.contains("expired") == true)
        }
    }

    @Test
    fun requestCodeRejectsNonGithubVerificationUri() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody(
                    """{"device_code":"dev-123","user_code":"ABCD-1234","verification_uri":"https://evil.example/login/device","expires_in":900,"interval":5}""",
                ),
            )
            val auth = GitHubDeviceAuth(OkHttpClient(), baseUrl = server.url("/"), delayMs = {})
            val error = runCatching { auth.requestCode("Iv23liTestClientId") }.exceptionOrNull()
            check(error?.message?.contains("invalid verification URL") == true)
        }
    }

    @Test
    fun refreshTokenRotatesCredentialsWithoutClientSecret() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"ghu_new","refresh_token":"ghr_new","expires_in":28800,"token_type":"bearer"}""",
                ),
            )
            server.enqueue(MockResponse().setBody("""{"error":"bad_refresh_token"}"""))
            val auth = GitHubDeviceAuth(
                OkHttpClient(),
                baseUrl = server.url("/"),
                delayMs = {},
                nowMs = { 5_000_000L },
            )
            val current = GitHubCredential(
                accessToken = "ghu_old",
                refreshToken = "ghr_old",
                expiresAtMs = 4_000_000L,
                clientId = "Iv23liTestClientId",
                isDeviceAuth = true,
            )
            val rotated = auth.refreshToken(current)
            check(rotated.accessToken == "ghu_new")
            check(rotated.refreshToken == "ghr_new")
            check(rotated.expiresAtMs == 5_000_000L + 28_800_000L)
            val req = server.takeRequest(2, TimeUnit.SECONDS)!!
            val body = req.body.readUtf8()
            check("client_id=Iv23liTestClientId" in body)
            check("grant_type=refresh_token" in body)
            check("refresh_token=ghr_old" in body)
            check("client_secret" !in body)
            val reauth = runCatching { auth.refreshToken(rotated) }.exceptionOrNull()
            check(reauth is GitHubReauthRequired)
        }
    }

    @Test
    fun credentialSerializationRedactsToStringAndParsesLegacyPat() {
        val pat = GitHubCredential.parse("github_pat_legacy123")
        check(pat.accessToken == "github_pat_legacy123")
        check(!pat.isDeviceAuth)
        check(!pat.isExpiringSoon(Long.MAX_VALUE))
        check("github_pat_legacy123" !in pat.toString())

        val device = GitHubCredential(
            accessToken = "ghu_secret",
            refreshToken = "ghr_secret",
            expiresAtMs = 500_000L,
            clientId = "Iv23liTestClientId",
            isDeviceAuth = true,
        )
        check("ghu_secret" !in device.toString())
        check("ghr_secret" !in device.toString())
        check(!device.isExpiringSoon(300_000L))
        check(device.isExpiringSoon(400_000L))
        val parsed = GitHubCredential.parse(device.serialize())
        check(parsed == device)
    }
}
