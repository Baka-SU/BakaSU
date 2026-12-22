package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bakasu.bakasu.data.count.CountRepository
import org.bakasu.bakasu.data.module.ModuleRepository
import org.bakasu.bakasu.data.packageinfo.SuperUserRepository
import org.bakasu.bakasu.data.shell.KsuCliRepository
import org.bakasu.bakasu.data.system.HomeStateRepository
import org.bakasu.bakasu.domain.model.HomeDashboardState
import org.bakasu.bakasu.domain.model.HomeSystemInfo
import org.bakasu.bakasu.domain.model.ManagerUpdateChannel
import org.bakasu.bakasu.domain.usecase.CheckManagerUpdateUseCase
import org.bakasu.bakasu.domain.usecase.GetAppPreferencesUseCase
import org.bakasu.bakasu.domain.usecase.GetHomeBasicInfoUseCase
import org.bakasu.bakasu.domain.usecase.GetKernelStatusUseCase
import org.bakasu.bakasu.domain.usecase.GetManagerRuntimeInfoUseCase
import org.bakasu.bakasu.domain.usecase.GetSuSFSStatusUseCase
import org.bakasu.bakasu.domain.usecase.IsNetworkAvailableUseCase
import org.bakasu.bakasu.domain.usecase.IsSoftRebootPreferredUseCase
import org.bakasu.bakasu.domain.usecase.RebootUseCase
import org.bakasu.bakasu.domain.usecase.UpdateAppPreferencesUseCase

typealias HomeUiState = HomeDashboardState

sealed interface HomeUiAction {
    data object AwaitInitialData : HomeUiAction
    data class Refresh(val showIndicator: Boolean = true) : HomeUiAction
    data class SetSimpleMode(val enabled: Boolean) : HomeUiAction
    data class SetNavigationBarBadge(val enabled: Boolean) : HomeUiAction
    data class SetHomeCardIcons(val enabled: Boolean) : HomeUiAction
    data class Reboot(val reason: String) : HomeUiAction
    data object RebootForKsudWarning : HomeUiAction
}

sealed interface HomeUiEvent {
    data class Error(val message: String) : HomeUiEvent
}

class HomeViewModel(
    val homeStateRepository: HomeStateRepository,
    superUserRepository: SuperUserRepository,
    moduleRepository: ModuleRepository,
    private val countRepository: CountRepository,
    private val ksuCliRepository: KsuCliRepository,
    private val checkManagerUpdate: CheckManagerUpdateUseCase,
    private val getKernelStatus: GetKernelStatusUseCase,
    private val getManagerRuntimeInfo: GetManagerRuntimeInfoUseCase,
    private val getSuSFSStatus: GetSuSFSStatusUseCase,
    private val getBasicInfo: GetHomeBasicInfoUseCase,
    private val isNetworkAvailable: IsNetworkAvailableUseCase,
    private val getPreferences: GetAppPreferencesUseCase,
    private val updatePreferences: UpdateAppPreferencesUseCase,
    private val reboot: RebootUseCase,
    private val isSoftRebootPreferred: IsSoftRebootPreferredUseCase,
) : ViewModel() {
    val uiState = combine(
        homeStateRepository.state,
        superUserRepository.state,
        moduleRepository.installedModules,
        countRepository.state,
    ) { homeState, superUserState, moduleState, countState ->
        val superuserCount = if (superUserState.groups.isNotEmpty()) {
            superUserState.groups.filter { it.allowSu }.size
        } else {
            countState.superuserCount
        }
        val moduleCount = if (moduleState.modules.isNotEmpty()) {
            moduleState.modules.size
        } else {
            countState.moduleCount
        }
        homeState.copy(
            systemInfo = homeState.systemInfo.copy(
                moduleCount = moduleCount,
                superuserCount = superuserCount,
                zygiskImplement = ksuCliRepository.getZygiskImplement(),
                metaModuleImplement = ksuCliRepository.getMetaModuleImplement(),
            ),
        )
    }.flowOn(Dispatchers.IO).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    private val mutableEvents = MutableSharedFlow<HomeUiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<HomeUiEvent> = mutableEvents.asSharedFlow()

    private val refreshMutex = Mutex()
    private var refreshJob: Job? = null
    private var updateJob: Job? = null

    init {
        applyUserSettings()
        viewModelScope.launch { countRepository.refresh() }
    }

    suspend fun awaitInitialData() {
        refreshData(refreshUI = false).join()
    }

    fun refreshData(refreshUI: Boolean = false): Job {
        if (!refreshUI) {
            refreshJob?.takeIf(Job::isActive)?.let { return it }
            if (uiState.value.isInitialDataLoaded) return completedJob()
        }
        refreshManagerUpdates(force = refreshUI)
        return viewModelScope.launch {
            refreshMutex.withLock {
                homeStateRepository.update { it.copy(isRefreshing = refreshUI) }
                try {
                    applyUserSettings()
                    val kernelStatus = runCatching { getKernelStatus() }
                        .getOrElse { uiState.value.systemStatus }
                    homeStateRepository.update {
                        it.copy(systemStatus = kernelStatus, isCoreDataLoaded = true)
                    }

                    val includeSelinuxStatus = !uiState.value.isInitialDataLoaded
                    val basic = async {
                        getBasicInfo(
                            managerUapiVersion = kernelStatus.managerUAPIVersion,
                            includeSelinuxStatus = includeSelinuxStatus,
                        )
                    }
                    val managers = async { getManagerRuntimeInfo() }
                    val susfs = async { getSuSFSStatus() }
                    val ksudInitialized = async { ksuCliRepository.isLastSuccessfulBoot() }
                    val basicInfo = basic.await()
                    val managerInfo = managers.await()
                    val susfsInfo = susfs.await()
                    val isKsudInitialized = ksudInitialized.await()
                    homeStateRepository.update { current ->
                        current.copy(
                            systemInfo = HomeSystemInfo(
                                architecture = basicInfo.architecture,
                                kernelRelease = basicInfo.kernelRelease,
                                androidVersion = basicInfo.androidVersion,
                                deviceModel = basicInfo.deviceModel,
                                managerVersion = basicInfo.managerVersion,
                                selinuxStatus = current.systemInfo.selinuxStatus.ifEmpty {
                                    basicInfo.selinuxStatus
                                },
                                susfsEnabled = susfsInfo.enabled,
                                susfsVersionSupported = susfsInfo.enabled,
                                susfsVersion = susfsInfo.version,
                                susfsFeatures = susfsInfo.enabledFeatures,
                                managersList = managerInfo,
                                isDynamicSignEnabled = managerInfo.dynamicSignatureEnabled,
                                seccompStatus = basicInfo.seccompStatus,
                            ),
                            isInitialDataLoaded = true,
                            isExtendedDataLoaded = true,
                            showKsudWarning = kernelStatus.isManager &&
                                kernelStatus.isFullFeatured &&
                                !isKsudInitialized,
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    mutableEvents.emit(HomeUiEvent.Error(error.message.orEmpty()))
                } finally {
                    homeStateRepository.update {
                        it.copy(isInitialDataLoaded = true, isRefreshing = false)
                    }
                }
            }
        }.also { refreshJob = it }
    }
    fun handleSimpleModeChange(enabled: Boolean) {
        updatePreferences { it.copy(simpleMode = enabled) }
        applyUserSettings()
    }

    fun handleNavigationBarBadgeChange(enabled: Boolean) {
        updatePreferences { it.copy(showNavigationBarBadge = enabled) }
        applyUserSettings()
    }

    fun handleHomeCardIconsChange(enabled: Boolean) {
        updatePreferences { it.copy(showHomeCardIcons = enabled) }
        applyUserSettings()
    }

    fun dispatch(action: HomeUiAction) {
        when (action) {
            HomeUiAction.AwaitInitialData -> viewModelScope.launch { awaitInitialData() }

            is HomeUiAction.Refresh -> refreshData(action.showIndicator)

            is HomeUiAction.SetSimpleMode -> handleSimpleModeChange(action.enabled)

            is HomeUiAction.SetNavigationBarBadge -> handleNavigationBarBadgeChange(action.enabled)

            is HomeUiAction.SetHomeCardIcons -> handleHomeCardIconsChange(action.enabled)

            is HomeUiAction.Reboot -> viewModelScope.launch {
                reboot(action.reason).onFailure {
                    mutableEvents.tryEmit(HomeUiEvent.Error(it.message.orEmpty()))
                }
            }

            HomeUiAction.RebootForKsudWarning -> viewModelScope.launch {
                val reason = if (isSoftRebootPreferred()) "soft_reboot" else ""
                reboot(reason).onFailure {
                    mutableEvents.tryEmit(HomeUiEvent.Error(it.message.orEmpty()))
                }
            }
        }
    }

    private fun refreshManagerUpdates(force: Boolean) {
        val preferences = getPreferences()
        val stableEnabled = preferences.checkManagerUpdate
        val betaEnabled = preferences.checkBetaUpdate
        if (!stableEnabled && !betaEnabled) {
            homeStateRepository.update {
                it.copy(
                    stableManagerUpdate = null,
                    betaManagerUpdate = null,
                    isBetaManagerUpdateCheckFailed = false,
                )
            }
            return
        }
        if (!isNetworkAvailable()) return
        if (!force && updateJob?.isActive == true) return
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            if (stableEnabled) {
                launch {
                    val update =
                        runCatching { checkManagerUpdate(ManagerUpdateChannel.STABLE) }.getOrNull()
                    homeStateRepository.update { it.copy(stableManagerUpdate = update) }
                }
            }
            if (betaEnabled) {
                launch {
                    val result = runCatching { checkManagerUpdate(ManagerUpdateChannel.BETA) }
                    homeStateRepository.update {
                        it.copy(
                            betaManagerUpdate = result.getOrNull(),
                            isBetaManagerUpdateCheckFailed = result.isFailure,
                        )
                    }
                }
            }
        }
    }

    private fun applyUserSettings() {
        val preferences = getPreferences()
        homeStateRepository.update {
            it.copy(
                isSimpleMode = preferences.simpleMode,
                showNavigationBarBadge = preferences.showNavigationBarBadge,
                showHomeCardIcons = preferences.showHomeCardIcons,
            )
        }
    }

    private fun completedJob(): Job = Job().apply { complete() }
}
