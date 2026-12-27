package org.bakasu.bakasu.ui.navigation

import android.os.Parcelable
import java.util.UUID
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

/**
 * Type-safe navigation keys for Navigation.
 * Each destination is a NavKey (data object/data class) and can be saved/restored in the back stack.
 */
@Serializable
sealed interface Route :
    NavKey,
    Parcelable {
    @Parcelize
    @Serializable
    data object About : Route

    @Parcelize
    @Serializable
    data object OpenSourceLicense : Route

    @Parcelize
    @Serializable
    data object Sulog : Route

    @Parcelize
    @Serializable
    data object Main : Route

    @Parcelize
    @Serializable
    data object Home : Route

    @Parcelize
    @Serializable
    data object SuperUser : Route

    @Parcelize
    @Serializable
    data object Module : Route

    @Parcelize
    @Serializable
    data object Settings : Route

    @Parcelize
    @Serializable
    data object AppProfileTemplate : Route

    @Parcelize
    @Serializable
    data class TemplateEditor(
        val templateId: String,
        val readOnly: Boolean,
        val isCreation: Boolean = false,
    ) : Route

    @Parcelize
    @Serializable
    data class AppProfile(val uid: Int, val packageName: String) : Route

    @Parcelize
    @Serializable
    data class Install(val preselectedKernelUri: String?) : Route

    @Parcelize
    @Serializable
    data class ModuleRepoDetail(val moduleId: String, val repositoryUrl: String) : Route

    @Parcelize
    @Serializable
    data class RepositoryModules(val repositoryUrl: String) : Route

    @Parcelize
    @Serializable
    data object AddRepository : Route

    @Parcelize
    @Serializable
    data object ModuleRepo : Route

    @Parcelize
    @Serializable
    data class Flash(
        val flashType: String,
        val uris: List<String> = emptyList(),
        val currentIndex: Int = 0,
        val bootUri: String? = null,
        val lkmUri: String? = null,
        val kmi: String? = null,
        val ota: Boolean = false,
        val partition: String? = null,
        val allowShell: Boolean = false,
        val enableAdb: Boolean = false,
        val forceBackup: Boolean = false,
        val selinuxEnforcing: Boolean = true,
    ) : Route {
        companion object {
            const val TYPE_BOOT = "boot"
            const val TYPE_JAILBREAK = "jailbreak"
            const val TYPE_MODULE = "module"
            const val TYPE_MODULES = "modules"
            const val TYPE_MODULE_UPDATE = "module_update"
            const val TYPE_RESTORE = "restore"
            const val TYPE_UNINSTALL = "uninstall"

            fun boot(
                bootUri: String?,
                lkmUri: String?,
                kmi: String?,
                ota: Boolean,
                partition: String?,
                allowShell: Boolean = false,
                enableAdb: Boolean = false,
                forceBackup: Boolean = false,
            ) = Flash(
                flashType = TYPE_BOOT,
                bootUri = bootUri,
                lkmUri = lkmUri,
                kmi = kmi,
                ota = ota,
                partition = partition,
                allowShell = allowShell,
                enableAdb = enableAdb,
                forceBackup = forceBackup,
            )

            fun jailbreak(
                lkmUri: String?,
                kmi: String?,
                selinuxEnforcing: Boolean,
                allowShell: Boolean = false,
            ) = Flash(
                flashType = TYPE_JAILBREAK,
                lkmUri = lkmUri,
                kmi = kmi,
                selinuxEnforcing = selinuxEnforcing,
                allowShell = allowShell,
            )

            fun module(uri: String) = Flash(TYPE_MODULE, uris = listOf(uri))
            fun modules(uris: List<String>, currentIndex: Int = 0) = Flash(TYPE_MODULES, uris = uris, currentIndex = currentIndex)

            fun moduleUpdate(uri: String) = Flash(TYPE_MODULE_UPDATE, uris = listOf(uri))
            fun restore() = Flash(TYPE_RESTORE)
            fun uninstall() = Flash(TYPE_UNINSTALL)
        }
    }

    @Parcelize
    @Serializable
    data class ExecuteModuleAction(val moduleId: String, val fromShortcut: Boolean) : Route

    @Parcelize
    @Serializable
    data class ScriptRun(
        val uri: String,
        val registryId: String? = null,
        val expectedSize: Long? = null,
        val expectedSha256: String? = null,
        val offerInstall: Boolean = false,
        val displayName: String? = null,
        val visitId: String = UUID.randomUUID().toString(),
    ) : Route

    @Parcelize
    @Serializable
    data object SuSFSConfig : Route

    @Parcelize
    @Serializable
    data object ThemeSettings : Route

    @Parcelize
    @Serializable
    data object WearBridgeSettings : Route

    @Parcelize
    @Serializable
    data object UmountManager : Route

    @Parcelize
    @Serializable
    data object ProtectPartitions : Route

    @Parcelize
    @Serializable
    data object DynamicManager : Route

    @Parcelize
    @Serializable
    data class KernelFlash(
        val kernelUri: String,
        val selectedSlot: String?,
        val skipKsud: Boolean = false,
    ) : Route
}
