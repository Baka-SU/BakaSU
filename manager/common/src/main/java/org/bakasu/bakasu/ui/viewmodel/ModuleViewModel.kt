package org.bakasu.bakasu.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.ModulePreferencesRepository
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsMessage
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.domain.model.MetaModuleStatus
import org.bakasu.bakasu.domain.model.ModuleUpdateVerification
import org.bakasu.bakasu.domain.usecase.CalculateInstalledModuleSizeUseCase
import org.bakasu.bakasu.domain.usecase.ConfigureActionsSourceUseCase
import org.bakasu.bakasu.domain.usecase.GetAppPreferencesUseCase
import org.bakasu.bakasu.domain.usecase.GetModuleUpdateChangelogUseCase
import org.bakasu.bakasu.domain.usecase.IsSoftRebootPreferredUseCase
import org.bakasu.bakasu.domain.usecase.ObserveInstalledModulesUseCase
import org.bakasu.bakasu.domain.usecase.PrepareActionsBuildUseCase
import org.bakasu.bakasu.domain.usecase.RebootUseCase
import org.bakasu.bakasu.domain.usecase.RefreshInstalledModulesUseCase
import org.bakasu.bakasu.domain.usecase.ResolveModuleUpdateUseCase
import org.bakasu.bakasu.domain.usecase.SetModuleEnabledUseCase
import org.bakasu.bakasu.domain.usecase.SetModuleRemovedUseCase
import org.bakasu.bakasu.domain.usecase.TransliterateTextUseCase
import org.bakasu.bakasu.domain.usecase.UpdateCachedModuleEnabledUseCase

data class ModuleUiState(
    val moduleList: List<InstalledModule> = emptyList(),
    val moduleSizes: Map<String, String> = emptyMap(),
    val isRefreshing: Boolean = false,
    val search: String = "",
    val sortEnabledFirst: Boolean = false,
    val sortActionFirst: Boolean = false,
    val hasModuleRequireMount: Boolean = false,
    val hasMagisk: Boolean = false,
    val metaModuleStatus: MetaModuleStatus = MetaModuleStatus.MISSING,
    val isNeedRefresh: Boolean = false,
    val showMoreModuleInfo: Boolean = false,
    val pendingRemovals: Set<String> = emptySet(),
)

sealed interface ModuleUiAction {
    data object LoadInitialData : ModuleUiAction
    data class Refresh(val manual: Boolean = false) : ModuleUiAction
    data object ReloadSettings : ModuleUiAction
    data class Search(val query: String) : ModuleUiAction
    data class Sort(val enabledFirst: Boolean, val actionFirst: Boolean) : ModuleUiAction
    data class SetShowMoreInfo(val enabled: Boolean) : ModuleUiAction
    data class LoadSize(val moduleId: String) : ModuleUiAction
    data object MarkNeedRefresh : ModuleUiAction
    data class UpdateCachedEnabled(val moduleId: String, val enabled: Boolean) : ModuleUiAction
    data class SetEnabled(val moduleId: String, val enabled: Boolean) : ModuleUiAction
    data class SetRemoved(val moduleId: String, val removed: Boolean) : ModuleUiAction
    data object Reboot : ModuleUiAction
}

sealed interface ModuleUiEvent {
    data class Error(val message: String) : ModuleUiEvent
    data object RefreshCompleted : ModuleUiEvent
    data object LocalNetworkPermissionRequired : ModuleUiEvent
    data class EnabledChanged(
        val moduleId: String,
        val enabled: Boolean,
        val successful: Boolean,
    ) : ModuleUiEvent

    data class RemovedChanged(
        val moduleId: String,
        val removed: Boolean,
        val successful: Boolean,
    ) : ModuleUiEvent
}

private data class ModuleControls(
    val search: String = "",
    val isNeedRefresh: Boolean = false,
    val moduleSizes: Map<String, String> = emptyMap(),
    val pendingRemovals: Set<String> = emptySet(),
    val sortEnabledSnapshot: Map<String, Boolean> = emptyMap(),
)

class ModuleViewModel(
    observeInstalledModules: ObserveInstalledModulesUseCase,
    private val modulePreferences: ModulePreferencesRepository,
    private val refreshInstalledModules: RefreshInstalledModulesUseCase,
    private val calculateModuleSize: CalculateInstalledModuleSizeUseCase,
    private val updateCachedModuleEnabledUseCase: UpdateCachedModuleEnabledUseCase,
    private val getPreferences: GetAppPreferencesUseCase,
    private val transliterateText: TransliterateTextUseCase,
    private val setModuleEnabled: SetModuleEnabledUseCase,
    private val setModuleRemoved: SetModuleRemovedUseCase,
    private val reboot: RebootUseCase,
    private val isSoftRebootPreferred: IsSoftRebootPreferredUseCase,
    private val resolveModuleUpdate: ResolveModuleUpdateUseCase,
    private val getModuleUpdateChangelog: GetModuleUpdateChangelogUseCase,
    private val savedState: SavedStateHandle,
    private val device: ManagerDevice,
    private val configureActionsSource: ConfigureActionsSourceUseCase,
    private val prepareActionsBuild: PrepareActionsBuildUseCase,
) : ViewModel() {
    private val sourceState = observeInstalledModules()
    private var refreshJob: Job? = null
    private val controls = MutableStateFlow(ModuleControls(search = savedState["module-search"] ?: ""))
    private val mutableEvents = MutableSharedFlow<ModuleUiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<ModuleUiEvent> = mutableEvents.asSharedFlow()

    val state: StateFlow<ModuleUiState> = combine(
        sourceState,
        controls,
        modulePreferences.preferences,
    ) { source, local, preferences ->
        ModuleUiState(
            moduleList = buildModuleList(
                modules = source.modules,
                search = local.search,
                sortEnabledFirst = preferences.sortEnabledFirst,
                sortActionFirst = preferences.sortActionFirst,
                enabledSnapshot = local.sortEnabledSnapshot,
            ),
            moduleSizes = local.moduleSizes,
            isRefreshing = source.refreshing,
            search = local.search,
            sortEnabledFirst = preferences.sortEnabledFirst,
            sortActionFirst = preferences.sortActionFirst,
            hasModuleRequireMount = source.hasModuleRequireMount,
            hasMagisk = source.hasMagisk,
            metaModuleStatus = source.metaModuleStatus,
            isNeedRefresh = local.isNeedRefresh,
            showMoreModuleInfo = preferences.showMoreModuleInfo,
            pendingRemovals = local.pendingRemovals,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ModuleUiState())
    val uiState: StateFlow<ModuleUiState> = state

    suspend fun actionsSource(id: String) = runCatching { configureActionsSource.source(id) }
    suspend fun prepareActions(module: InstalledModule, selection: ActionsUpdates.BuildSelection?, selected: ActionsArtifact?) = prepareActionsBuild(module, selection, selected)

    // Reports why a build chosen for this module may no longer be installed, or null when it still may.
    suspend fun actionsBuildConflict(module: InstalledModule, source: ActionsSource, checkUpdate: Boolean): ActionsMessage? {
        val saved = actionsSource(module.id).getOrElse { return ActionsMessage(R.string.actions_source_read_error) }
        val current = sourceState.value.modules.firstOrNull { it.id == module.id }
        val unchanged = current != null && !current.remove && !current.update && current.dirId == module.dirId &&
            current.versionCode == module.versionCode && current.version == module.version &&
            (!checkUpdate || current.moduleUpdate == module.moduleUpdate)
        return if (unchanged && saved == source) null else ActionsMessage(R.string.actions_state_changed)
    }

    fun releasePreparedActions(uri: Uri) = prepareActionsBuild.release(uri)

    suspend fun resolveUpdate(module: InstalledModule): ModuleUpdateVerification {
        val update = module.moduleUpdate ?: return ModuleUpdateVerification.Rejected
        return resolveModuleUpdate(module.id, module.updateJson, update.zipUrl, update.versionCode)
    }

    suspend fun loadUpdateChangelog(url: String, configuredSource: String) = getModuleUpdateChangelog(url, configuredSource)

    fun canInstallUpdate(module: InstalledModule, verification: ModuleUpdateVerification): Boolean = when (verification) {
        ModuleUpdateVerification.Rejected -> false
        ModuleUpdateVerification.Legacy -> true
        is ModuleUpdateVerification.Registry -> isUpdateCurrent(module, verification)
    }

    fun isUpdateCurrent(module: InstalledModule, update: ModuleUpdateVerification.Registry): Boolean = resolveModuleUpdate.isCurrent(update) && sourceState.value.modules.any {
        it.id == module.id && !it.remove && it.versionCode == module.versionCode &&
            it.updateJson == module.updateJson && it.moduleUpdate == module.moduleUpdate
    }

    fun dispatch(action: ModuleUiAction) {
        when (action) {
            ModuleUiAction.LoadInitialData -> if (
                (!sourceState.value.hasLoaded || controls.value.isNeedRefresh) &&
                !sourceState.value.refreshing && refreshJob?.isActive != true
            ) {
                refresh(false)
            }

            is ModuleUiAction.Refresh -> refresh(action.manual)

            ModuleUiAction.ReloadSettings -> modulePreferences.reload()

            is ModuleUiAction.Search -> {
                savedState["module-search"] = action.query
                controls.update { it.copy(search = action.query) }
            }

            is ModuleUiAction.Sort -> {
                modulePreferences.setSort(action.enabledFirst, action.actionFirst)
                controls.update { it.copy(sortEnabledSnapshot = currentEnabledSnapshot()) }
            }

            is ModuleUiAction.SetShowMoreInfo -> {
                modulePreferences.setShowMoreInfo(action.enabled)
            }

            is ModuleUiAction.LoadSize -> viewModelScope.launch {
                val size = formatFileSize(calculateModuleSize(action.moduleId))
                controls.update { current ->
                    current.copy(moduleSizes = current.moduleSizes + (action.moduleId to size))
                }
            }

            ModuleUiAction.MarkNeedRefresh -> controls.update { it.copy(isNeedRefresh = true) }

            is ModuleUiAction.UpdateCachedEnabled ->
                updateCachedModuleEnabledUseCase(action.moduleId, action.enabled)

            is ModuleUiAction.SetEnabled -> viewModelScope.launch {
                val successful = setModuleEnabled(action.moduleId, action.enabled).isSuccess
                mutableEvents.emit(
                    ModuleUiEvent.EnabledChanged(action.moduleId, action.enabled, successful),
                )
            }

            is ModuleUiAction.SetRemoved -> {
                if (action.moduleId in controls.value.pendingRemovals) return
                controls.update { it.copy(pendingRemovals = it.pendingRemovals + action.moduleId) }
                viewModelScope.launch {
                    try {
                        val successful = setModuleRemoved(action.moduleId, action.removed).isSuccess
                        mutableEvents.emit(ModuleUiEvent.RemovedChanged(action.moduleId, action.removed, successful))
                    } finally {
                        controls.update { it.copy(pendingRemovals = it.pendingRemovals - action.moduleId) }
                    }
                }
            }

            ModuleUiAction.Reboot -> viewModelScope.launch {
                val reason = if (isSoftRebootPreferred()) "soft_reboot" else ""
                reboot(reason).onFailure { mutableEvents.tryEmit(ModuleUiEvent.Error(it.message.orEmpty())) }
            }
        }
    }
    private fun refresh(manual: Boolean) {
        refreshJob = viewModelScope.launch { refreshNow(manual) }
    }

    private fun isModuleUpdateCheckEnabled(): Boolean = getPreferences().let { it.checkModuleUpdate ?: it.checkManagerUpdate }

    private suspend fun refreshNow(manual: Boolean) {
        refreshInstalledModules(manual, isModuleUpdateCheckEnabled())
            .onSuccess { needsLocalNetworkPermission ->
                controls.update {
                    it.copy(
                        isNeedRefresh = false,
                        sortEnabledSnapshot = currentEnabledSnapshot(),
                    )
                }
                mutableEvents.tryEmit(ModuleUiEvent.RefreshCompleted)
                if (needsLocalNetworkPermission) mutableEvents.emit(ModuleUiEvent.LocalNetworkPermissionRequired)
            }
            .onFailure { error ->
                mutableEvents.tryEmit(ModuleUiEvent.Error(error.message.orEmpty()))
            }
    }

    private fun currentEnabledSnapshot(): Map<String, Boolean> = sourceState.value.modules.associate { it.dirId to it.enabled }

    private fun buildModuleList(
        modules: List<InstalledModule>,
        search: String,
        sortEnabledFirst: Boolean,
        sortActionFirst: Boolean,
        enabledSnapshot: Map<String, Boolean>,
    ): List<InstalledModule> {
        val comparator = compareBy<InstalledModule>(
            {
                val executable = it.hasWebUi || it.hasActionScript
                val enabled = enabledSnapshot[it.dirId] ?: it.enabled
                when {
                    it.metamodule -> 0

                    sortEnabledFirst && sortActionFirst -> when {
                        enabled && executable -> 1
                        enabled -> 2
                        executable -> 3
                        else -> 4
                    }

                    sortEnabledFirst -> if (enabled) 1 else 2

                    sortActionFirst -> if (executable) 1 else 2

                    else -> 1
                }
            },
            { if (sortEnabledFirst) !(enabledSnapshot[it.dirId] ?: it.enabled) else false },
            { if (sortActionFirst) !(it.hasWebUi || it.hasActionScript) else false },
        ).thenBy(Collator.getInstance(Locale.getDefault()), InstalledModule::id)

        return modules.filter { module ->
            module.id.contains(search, ignoreCase = true) ||
                module.name.contains(search, ignoreCase = true) ||
                transliterateText(module.name).contains(search, ignoreCase = true)
        }.sortedWith(comparator)
    }
}

fun formatFileSize(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    val tb = gb * 1024
    return when {
        bytes >= tb -> "%.2f TB".format(bytes / tb)
        bytes >= gb -> "%.2f GB".format(bytes / gb)
        bytes >= mb -> "%.2f MB".format(bytes / mb)
        bytes >= kb -> "%.2f KB".format(bytes / kb)
        else -> "$bytes B"
    }
}
