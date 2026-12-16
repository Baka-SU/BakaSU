package org.bakasu.bakasu.data.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.json.Json
import org.bakasu.bakasu.domain.model.ProxyConfig
import org.bakasu.bakasu.domain.model.ProxyCredentials

private fun proxyKey(create: Boolean): SecretKey {
    val alias = "network_proxy_credentials"
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val key = store.getKey(alias, null) as? SecretKey
    if (key != null) return key
    if (!create) throw IOException("Proxy key unavailable")

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
        KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build(),
    )
    return generator.generateKey()
}

private val ProxyConfig.endpointBytes get() = "${type.name}://$host:$port".encodeToByteArray()

internal fun ProxyConfig.encryptCredentials(): ProxyConfig {
    val credentials = newCredentials ?: return this
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, proxyKey(create = true))
    cipher.updateAAD(endpointBytes)
    val payload = Json.encodeToString(ProxyCredentials.serializer(), credentials).encodeToByteArray()
    val encrypted = Base64.encodeToString(cipher.iv + cipher.doFinal(payload), Base64.NO_WRAP)
    return copy(encryptedCredentials = encrypted, newCredentials = null)
}

internal fun ProxyConfig.decryptCredentials(): ProxyCredentials = try {
    val encrypted = Base64.decode(checkNotNull(encryptedCredentials), Base64.NO_WRAP)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    // Android Keystore generates a 12-byte IV for AES-GCM.
    cipher.init(Cipher.DECRYPT_MODE, proxyKey(create = false), GCMParameterSpec(128, encrypted, 0, 12))
    cipher.updateAAD(endpointBytes)
    val payload = cipher.doFinal(encrypted, 12, encrypted.size - 12)
    Json.decodeFromString(ProxyCredentials.serializer(), payload.decodeToString())
} catch (error: Exception) {
    throw IOException("Unable to read proxy credentials", error)
}
