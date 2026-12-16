package org.bakasu.bakasu.ui.util

import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ProxyConfig
import org.bakasu.bakasu.domain.model.ProxyCredentials
import org.bakasu.bakasu.domain.model.ProxyType

class ProxyForm(
    initial: ProxyConfig,
    type: ProxyType,
    host: String,
    port: String,
    authenticate: Boolean,
    username: String,
    password: String,
) {
    private val address = host.trim()
    private val number = port.trim().takeIf { it.all(Char::isDigit) }?.toIntOrNull()
    private val validHost = ProxyConfig.isValidHost(address)
    private val validPort = number != null && number in 1..65535
    private val endpoint = if (type != ProxyType.SYSTEM && validHost && validPort) {
        ProxyConfig(type, address.removeSurrounding("[", "]"), checkNotNull(number))
    } else {
        null
    }

    val hostError = if (type != ProxyType.SYSTEM && host.isNotEmpty() && !validHost) R.string.proxy_invalid_host else null
    val portError = if (type != ProxyType.SYSTEM && port.isNotEmpty() && !validPort) R.string.proxy_invalid_port else null
    val showCredentials = type != ProxyType.SYSTEM && authenticate
    private val canKeepCredentials = initial.hasCredentials && endpoint == initial.copy(encryptedCredentials = null)
    val credentialHint = when {
        !showCredentials -> null
        canKeepCredentials -> R.string.proxy_keep_credentials
        else -> R.string.proxy_enter_credentials
    }
    val usernameError = when {
        !showCredentials -> null
        type == ProxyType.HTTP && (':' in username || username.any(Char::isISOControl)) -> R.string.proxy_invalid_username
        type == ProxyType.SOCKS5 && username.encodeToByteArray().size > 255 -> R.string.proxy_credential_too_long
        else -> null
    }
    val passwordError = when {
        !showCredentials -> null
        type == ProxyType.HTTP && password.any(Char::isISOControl) -> R.string.proxy_invalid_password
        type == ProxyType.SOCKS5 && password.encodeToByteArray().size > 255 -> R.string.proxy_credential_too_long
        else -> null
    }
    val config = when {
        type == ProxyType.SYSTEM -> ProxyConfig()
        !showCredentials -> endpoint
        canKeepCredentials && username.isEmpty() && password.isEmpty() -> initial
        username.isEmpty() || password.isEmpty() || usernameError != null || passwordError != null -> null
        else -> endpoint?.copy(newCredentials = ProxyCredentials(username, password))
    }
}
