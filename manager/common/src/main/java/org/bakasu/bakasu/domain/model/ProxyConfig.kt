package org.bakasu.bakasu.domain.model

import androidx.annotation.StringRes
import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.bakasu.bakasu.R

@Serializable
enum class ProxyType(@param:StringRes val label: Int) {
    SYSTEM(R.string.proxy_system),
    HTTP(R.string.proxy_http),
    SOCKS5(R.string.proxy_socks5),
}

@Serializable
class ProxyCredentials(val username: String, val password: String)

@Serializable
data class ProxyConfig(
    val type: ProxyType = ProxyType.SYSTEM,
    val host: String = "",
    val port: Int = 0,
    internal val encryptedCredentials: String? = null,
    @Transient internal val newCredentials: ProxyCredentials? = null,
) {
    companion object {
        fun isValidHost(host: String): Boolean {
            if (host.isBlank() || host.length > 253) return false
            val authority = if (':' in host && !host.startsWith('[')) "[$host]" else host
            return runCatching { URI("http://$authority").host == authority }.getOrDefault(false)
        }
    }

    val hasCredentials: Boolean get() = encryptedCredentials != null || newCredentials != null

    init {
        require(type == ProxyType.SYSTEM || (isValidHost(host) && port in 1..65535))
        require(type != ProxyType.SYSTEM || !hasCredentials)
    }
}
