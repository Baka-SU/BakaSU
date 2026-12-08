package org.bakasu.bakasu.domain.model

import android.net.Uri
import kotlinx.serialization.Serializable

@Serializable
enum class ModuleShortcutType(private val host: String) {
    Action("action"),
    WebUI("webui"),
    ;

    fun shortcutId(moduleId: String) = "module_${host}_$moduleId"

    fun uri(moduleId: String, token: String): Uri = Uri.Builder()
        .scheme("ksu")
        .authority(host)
        .appendQueryParameter("id", moduleId)
        .appendQueryParameter("token", token)
        .build()

    fun defaultIcon(module: InstalledModule): String? {
        val action = module.actionIconPath?.takeIf { it.isNotBlank() }
        val webUi = module.webUiIconPath?.takeIf { it.isNotBlank() }
        val path = when (this) {
            Action -> action ?: webUi
            WebUI -> webUi ?: action
        }
        return path?.let { "su:$it" }
    }
}
