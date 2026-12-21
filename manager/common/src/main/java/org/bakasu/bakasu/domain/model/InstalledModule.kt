package org.bakasu.bakasu.domain.model

import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import org.bakasu.bakasu.R

data class InstalledModule(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val versionCode: Int,
    val description: String,
    val enabled: Boolean,
    val update: Boolean,
    val remove: Boolean,
    val updateJson: String,
    val hasWebUi: Boolean,
    val hasActionScript: Boolean,
    val metamodule: Boolean,
    val actionIconPath: String?,
    val webUiIconPath: String?,
    val dirId: String,
    val moduleUpdate: ModuleUpdateMetadata?,
    val actionsUpdateError: ActionsMessage? = null,
)

class ModuleActions(module: InstalledModule, removalPending: Boolean) {
    val active = module.enabled && !module.remove && !module.update
    val canToggle = !removalPending && !module.remove && !module.update
    val canChangeRemoval = !removalPending
    val restoring = module.remove
    private val available = !removalPending && !module.remove
    val canOpenWebUi = available && module.enabled && module.hasWebUi
    val canExecute = available && module.enabled && module.hasActionScript
    val canUpdate = available && (module.moduleUpdate?.actionsArtifact != null || !module.moduleUpdate?.zipUrl.isNullOrBlank())
}

data class InstalledModulesState(
    val hasLoaded: Boolean = false,
    val modules: List<InstalledModule> = emptyList(),
    val refreshing: Boolean = false,
    val hasModuleRequireMount: Boolean = false,
    val hasMagisk: Boolean = false,
    val metaModuleStatus: MetaModuleStatus = MetaModuleStatus.MISSING,
)

@Serializable
data class ModulePreferences(
    val sortEnabledFirst: Boolean = false,
    val sortActionFirst: Boolean = false,
    val showMoreModuleInfo: Boolean = false,
)

enum class MetaModuleStatus(@param:StringRes val resId: Int? = null) {
    ACTIVE,
    MISSING(R.string.no_meta_module_installed),
    REMOVED(R.string.meta_module_removed),
    DISABLED(R.string.meta_module_disabled),
}
