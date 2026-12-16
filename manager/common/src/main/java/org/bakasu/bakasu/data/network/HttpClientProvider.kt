package org.bakasu.bakasu.data.network

import java.net.InetSocketAddress
import java.net.Proxy
import okhttp3.Authenticator
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.data.settings.decryptCredentials
import org.bakasu.bakasu.domain.model.ProxyConfig
import org.bakasu.bakasu.domain.model.ProxyType

class HttpClientProvider(
    private val base: OkHttpClient,
    private val settings: AppSettingsRepository,
) {
    private var config = ProxyConfig()
    private var client = base

    @Synchronized
    fun current(): OkHttpClient {
        val next = settings.proxy
        if (next == config) return client
        client = when (next.type) {
            ProxyType.SYSTEM -> base

            ProxyType.HTTP -> {
                val proxy = Proxy(Proxy.Type.HTTP, next.address)
                val builder = base.newBuilder().proxy(proxy)
                if (next.hasCredentials) {
                    val auth = HttpProxyAuth(proxy, next)
                    builder.connectionPool(ConnectionPool()).proxyAuthenticator(auth).addNetworkInterceptor(auth)
                }
                builder.build()
            }

            ProxyType.SOCKS5 -> {
                val builder = base.newBuilder()
                if (next.hasCredentials) {
                    val socks = Socks5SocketFactory(next)
                    builder.connectionPool(ConnectionPool()).proxy(Proxy.NO_PROXY).socketFactory(socks).dns(socks)
                } else {
                    builder.proxy(Proxy(Proxy.Type.SOCKS, next.address))
                }
                builder.build()
            }
        }
        config = next
        return client
    }
}

private val ProxyConfig.address: InetSocketAddress
    get() = InetSocketAddress.createUnresolved(host.removeSurrounding("[", "]"), port)

private class HttpProxyAuth(private val proxy: Proxy, config: ProxyConfig) :
    Authenticator,
    Interceptor {
    private val header = "Proxy-Authorization"
    private val credentials by lazy { config.decryptCredentials() }

    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        if (route?.proxy != proxy || request.header(header) != null) return null
        if (request.isHttps && request.method != "CONNECT") return null
        val basic = response.challenges().firstOrNull { it.scheme.equals("Basic", ignoreCase = true) } ?: return null
        val needsUtf8 = credentials.username.any { it.code > 255 } || credentials.password.any { it.code > 255 }
        val charset = if (needsUtf8) Charsets.UTF_8 else basic.charset
        val value = Credentials.basic(credentials.username, credentials.password, charset)
        return request.newBuilder().header(header, value).build()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header(header) == null) return chain.proceed(request)
        val clean = request.newBuilder().removeHeader(header).build()
        val response = chain.proceed(if (request.isHttps) clean else request)
        return response.newBuilder().request(clean).build()
    }
}
