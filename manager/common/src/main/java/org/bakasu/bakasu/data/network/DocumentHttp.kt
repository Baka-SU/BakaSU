package org.bakasu.bakasu.data.network

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.bakasu.bakasu.domain.model.DocumentFormat
import org.bakasu.bakasu.domain.model.DocumentPolicy
import org.bakasu.bakasu.domain.model.ModuleReadme

internal fun OkHttpClient.documentResponse(initial: Request, policy: DocumentPolicy, callTimeoutSeconds: Long? = null, onCall: (Call) -> Unit = {}): Response {
    require(callTimeoutSeconds == null || callTimeoutSeconds >= 0)
    val budget = callTimeoutSeconds?.takeIf { it > 0 }?.let { TimeUnit.SECONDS.toNanos(it) }
    val started = System.nanoTime()
    val transport = newBuilder().followRedirects(false).followSslRedirects(false).cookieJar(CookieJar.NO_COOKIES).build()
    var request = initial
    repeat(21) {
        val url = request.url.toString()
        if (!policy.allowsRequest(url, request.method)) throw IOException("Document request not allowed")
        val allowPrivate = policy.allowsPrivateAddress(url)
        val host = request.url.host.removePrefix("[").removeSuffix("]")
        if (!allowPrivate && (host.contains(':') || host.all { it.isDigit() || it == '.' }) &&
            !isPublicDocumentAddress(InetAddress.getByName(host))
        ) {
            throw IOException("Private document address not allowed")
        }
        val headers = request.headers.newBuilder()
        for (name in request.headers.names()) {
            if (name.lowercase() !in setOf("accept", "accept-language", "user-agent", "range", "cache-control")) headers.removeAll(name)
        }
        request = request.newBuilder().headers(headers.build()).build()
        val client = if (transport.proxy?.type() == Proxy.Type.HTTP || transport.socketFactory is Socks5SocketFactory) {
            transport
        } else {
            transport.newBuilder().dns(DocumentDns(dns, allowPrivate)).build()
        }
        val call = client.newCall(request)
        budget?.let {
            val remaining = it - (System.nanoTime() - started)
            if (remaining <= 0) throw SocketTimeoutException("Document request timed out")
            call.timeout().timeout(remaining, TimeUnit.NANOSECONDS)
        }
        onCall(call)
        val response = call.execute()
        if (!response.isRedirect) return response
        val next = response.header("Location")?.let { response.request.url.resolve(it) }
        response.close()
        if (next == null) throw IOException("Invalid document redirect")
        request = request.newBuilder().url(next).build()
    }
    throw IOException("Too many document redirects")
}

internal data class DocumentDns(private val delegate: Dns, private val allowPrivate: Boolean) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty() || (!allowPrivate && addresses.any { !isPublicDocumentAddress(it) })) {
            throw UnknownHostException("Private document address not allowed")
        }
        return addresses
    }
}

internal fun isPublicDocumentAddress(address: InetAddress): Boolean = !(address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress)

internal fun NetworkResponse.toDocument(policy: DocumentPolicy): ModuleReadme = ModuleReadme(
    content = body ?: error("Empty document"),
    baseUrl = url,
    format = if (header("Content-Type")?.substringBefore(';')?.trim()?.lowercase() in setOf("text/html", "application/xhtml+xml")) {
        DocumentFormat.HTML
    } else {
        DocumentFormat.MARKDOWN
    },
    policy = policy,
)
