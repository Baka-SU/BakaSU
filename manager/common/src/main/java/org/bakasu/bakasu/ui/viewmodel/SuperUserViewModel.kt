package org.bakasu.bakasu.ui.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AllowlistOperationResult
import org.bakasu.bakasu.domain.model.InstalledAppGroup
import org.bakasu.bakasu.domain.model.SuperUserLoadFailure
import org.bakasu.bakasu.domain.model.SuperUserState
import org.bakasu.bakasu.domain.usecase.BackupAllowlistUseCase
import org.bakasu.bakasu.domain.usecase.GetBooleanPreferenceUseCase
import org.bakasu.bakasu.domain.usecase.GetManagerRuntimeInfoUseCase
import org.bakasu.bakasu.domain.usecase.GetStringPreferenceUseCase
import org.bakasu.bakasu.domain.usecase.ImportAllowlistUseCase
import org.bakasu.bakasu.domain.usecase.ObserveSuperUserStateUseCase
import org.bakasu.bakasu.domain.usecase.RefreshSuperUsersUseCase
import org.bakasu.bakasu.domain.usecase.SetBooleanPreferenceUseCase
import org.bakasu.bakasu.domain.usecase.SetStringPreferenceUseCase
import org.bakasu.bakasu.domain.usecase.TransliterateTextUseCase

enum class SortType(@param:StringRes val displayNameRes: Int, val persistKey: String) {
    NAME(R.string.sort_name, "NAME"),
    INSTALL_TIME(R.string.sort_install_time, "INSTALL_TIME"),
    UPDATE_TIME(R.string.sort_update_time, "UPDATE_TIME"),
    SIZE(R.string.sort_size, "SIZE"),
    USAGE_FREQ(R.string.sort_usage_freq, "USAGE_FREQ"),
    ;

    companion object {
        fun fromPersistKey(key: String): SortType = entries.find { it.persistKey == key } ?: NAME
    }
}

data class SuperUserUiState(
    val appGroupList: List<InstalledAppGroup> = emptyList(),
    val search: String = "",
    val showSystemApps: Boolean = false,
    val currentSortType: SortType = SortType.NAME,
    val reverseOrder: Boolean = false,
    val managerUids: Set<Int> = emptySet(),
    val isRefreshing: Boolean = true,
    val loadFailure: SuperUserLoadFailure? = null,
) {
    val listFailure: SuperUserLoadFailure?
        get() = when (listState) {
            SuperUserListState.FAILED -> loadFailure
            SuperUserListState.EMPTY -> SuperUserLoadFailure.PACKAGE_LOAD_FAILED
            else -> null
        }

    val listState: SuperUserListState
        get() = when {
            appGroupList.isNotEmpty() -> SuperUserListState.CONTENT
            isRefreshing -> SuperUserListState.LOADING
            loadFailure != null -> SuperUserListState.FAILED
            search.isNotEmpty() -> SuperUserListState.NO_MATCHES
            else -> SuperUserListState.EMPTY
        }
}

enum class SuperUserListState { LOADING, FAILED, EMPTY, NO_MATCHES, CONTENT }

sealed interface SuperUserUiAction {
    data object LoadInitialData : SuperUserUiAction
    data object Refresh : SuperUserUiAction
    data class BackupAllowlist(val uri: String) : SuperUserUiAction
    data class RestoreAllowlist(val uri: String) : SuperUserUiAction
    data class Search(val query: String) : SuperUserUiAction
    data class SetShowSystemApps(val enabled: Boolean) : SuperUserUiAction
    data class SetSort(val sortType: SortType) : SuperUserUiAction
    data class SetReverseOrder(val enabled: Boolean) : SuperUserUiAction
    data object StatusChanged : SuperUserUiAction
}

sealed interface SuperUserUiEvent {
    data class AllowlistOperationFinished(
        val result: AllowlistOperationResult,
        val restore: Boolean,
    ) : SuperUserUiEvent
}

private data class SuperUserControls(
    val search: String = "",
    val showSystemApps: Boolean = false,
    val sortType: SortType = SortType.NAME,
    val reverseOrder: Boolean = false,
)

class SuperUserViewModel(
    observeSuperUserState: ObserveSuperUserStateUseCase,
    private val refreshSuperUsers: RefreshSuperUsersUseCase,
    private val backupAllowlistUseCase: BackupAllowlistUseCase,
    private val importAllowlistUseCase: ImportAllowlistUseCase,
    getBooleanPreference: GetBooleanPreferenceUseCase,
    getStringPreference: GetStringPreferenceUseCase,
    private val setBooleanPreference: SetBooleanPreferenceUseCase,
    private val setStringPreference: SetStringPreferenceUseCase,
    private val transliterateText: TransliterateTextUseCase,
    private val getManagerRuntimeInfo: GetManagerRuntimeInfoUseCase,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val sourceState = observeSuperUserState()
    private val controls = MutableStateFlow(
        SuperUserControls(
            search = savedState["app-search"] ?: "",
            showSystemApps = getBooleanPreference(KEY_SHOW_SYSTEM_APPS, false),
            sortType = SortType.fromPersistKey(
                getStringPreference(KEY_CURRENT_SORT_TYPE, SortType.NAME.persistKey)
                    ?: SortType.NAME.persistKey,
            ),
            reverseOrder = getBooleanPreference(KEY_REVERSE_ORDER, false),
        ),
    )
    private val mutableEvents = MutableSharedFlow<SuperUserUiEvent>(extraBufferCapacity = 1)
    private var refreshJob: Job? = null
    val events: SharedFlow<SuperUserUiEvent> = mutableEvents.asSharedFlow()

    private val managerUids = MutableStateFlow<Set<Int>>(emptySet())

    init {
        viewModelScope.launch {
            val info = runCatching { getManagerRuntimeInfo() }.getOrNull()
            managerUids.value = info?.managers?.map { it.uid }?.toSet().orEmpty()
        }
    }

    val state: StateFlow<SuperUserUiState> = combine(
        sourceState,
        controls,
        managerUids,
    ) { source, local, uids ->
        SuperUserUiState(
            appGroupList = buildAppGroupList(
                groups = source.groups,
                search = local.search,
                showSystemApps = local.showSystemApps,
                currentSortType = local.sortType,
                reverseOrder = local.reverseOrder,
                managerUids = uids,
            ),
            search = local.search,
            showSystemApps = local.showSystemApps,
            currentSortType = local.sortType,
            reverseOrder = local.reverseOrder,
            managerUids = uids,
            isRefreshing = source.refreshing || (!source.hasLoaded && source.loadFailure == null),
            loadFailure = source.loadFailure,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SuperUserUiState())
    val uiState: StateFlow<SuperUserUiState> = state

    fun dispatch(action: SuperUserUiAction) {
        when (action) {
            SuperUserUiAction.LoadInitialData -> if (sourceState.value.needsInitialLoad(refreshJob)) refresh()

            SuperUserUiAction.Refresh -> refresh()

            is SuperUserUiAction.BackupAllowlist -> viewModelScope.launch {
                mutableEvents.emit(
                    SuperUserUiEvent.AllowlistOperationFinished(
                        result = backupAllowlistUseCase(action.uri),
                        restore = false,
                    ),
                )
            }

            is SuperUserUiAction.RestoreAllowlist -> viewModelScope.launch {
                val result = importAllowlistUseCase(action.uri)
                if (result == AllowlistOperationResult.Success) {
                    notifySuperuserStatusChanged()
                }
                mutableEvents.emit(
                    SuperUserUiEvent.AllowlistOperationFinished(
                        result = result,
                        restore = true,
                    ),
                )
            }

            is SuperUserUiAction.Search -> {
                savedState["app-search"] = action.query
                controls.value = controls.value.copy(search = action.query)
            }

            is SuperUserUiAction.SetShowSystemApps -> {
                setBooleanPreference(KEY_SHOW_SYSTEM_APPS, action.enabled)
                controls.value = controls.value.copy(showSystemApps = action.enabled)
            }

            is SuperUserUiAction.SetSort -> {
                setStringPreference(KEY_CURRENT_SORT_TYPE, action.sortType.persistKey)
                controls.value = controls.value.copy(sortType = action.sortType)
            }

            is SuperUserUiAction.SetReverseOrder -> {
                setBooleanPreference(KEY_REVERSE_ORDER, action.enabled)
                controls.value = controls.value.copy(reverseOrder = action.enabled)
            }

            SuperUserUiAction.StatusChanged -> notifySuperuserStatusChanged()
        }
    }

    suspend fun fetchAppList() {
        refreshSuperUsers()
    }

    private fun notifySuperuserStatusChanged() {
        viewModelScope.launch {
            sourceState.first { !it.refreshing }
            refresh()
        }
    }

    private fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch { fetchAppList() }
    }

    private fun buildAppGroupList(
        groups: List<InstalledAppGroup>,
        search: String,
        showSystemApps: Boolean,
        currentSortType: SortType,
        reverseOrder: Boolean,
        managerUids: Set<Int>,
    ): List<InstalledAppGroup> = groups
        .filter { group ->
            group.apps.any { app ->
                app.label.contains(search, true) ||
                    app.displayIdentifier.contains(search, true) ||
                    transliterateText(app.label).contains(search, true)
            }
        }
        .filter { group ->
            group.isWebViewZygote || group.uid == 2000 || showSystemApps || group.apps.any { !it.isSystem }
        }
        .sortedWith { first, second ->
            val priority = groupPriority(first, managerUids)
                .compareTo(groupPriority(second, managerUids))
            if (priority != 0) {
                priority
            } else {
                val base = when (currentSortType) {
                    SortType.NAME ->
                        first.mainApp.label.compareTo(second.mainApp.label, true)

                    SortType.INSTALL_TIME ->
                        first.mainApp.firstInstallTime.compareTo(second.mainApp.firstInstallTime)

                    SortType.UPDATE_TIME ->
                        first.mainApp.lastUpdateTime.compareTo(second.mainApp.lastUpdateTime)

                    SortType.SIZE ->
                        first.mainApp.label.compareTo(second.mainApp.label, true)

                    SortType.USAGE_FREQ ->
                        first.mainApp.label.compareTo(second.mainApp.label, true)
                }
                if (reverseOrder) -base else base
            }
        }

    private fun groupPriority(group: InstalledAppGroup, managerUids: Set<Int>): Int = when {
        group.allowSu -> 0
        group.isRecentlyInstalled -> 1
        group.hasCustomProfile -> 2
        group.uid in managerUids -> 3
        else -> 4
    }

    private companion object {
        const val KEY_SHOW_SYSTEM_APPS = "show_system_apps"
        const val KEY_CURRENT_SORT_TYPE = "current_sort_type"
        const val KEY_REVERSE_ORDER = "reverse_order"
    }
}

internal fun SuperUserState.needsInitialLoad(refreshJob: Job?): Boolean = (!hasLoaded || loadFailure != null) && !refreshing && refreshJob?.isActive != true
