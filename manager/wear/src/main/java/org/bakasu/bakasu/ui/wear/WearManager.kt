package org.bakasu.bakasu.ui.wear

import android.content.Intent
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreProvider
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.PagerScaffoldDefaults
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.first
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.shortcut.WearModuleShortcutRepository
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.FlashOperation
import org.bakasu.bakasu.domain.model.HomeDashboardState
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.LkmSelection
import org.bakasu.bakasu.domain.usecase.FindModuleUpdateSourceUseCase
import org.bakasu.bakasu.domain.usecase.ResolveInstalledModuleIconUseCase
import org.bakasu.bakasu.ui.theme.SharedThemeConfig
import org.bakasu.bakasu.ui.util.ActivityResumeEffect
import org.bakasu.bakasu.ui.util.rememberTemplateImport
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerOperation
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiAction
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiEvent
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerViewModel
import org.bakasu.bakasu.ui.viewmodel.HomeUiAction
import org.bakasu.bakasu.ui.viewmodel.HomeUiEvent
import org.bakasu.bakasu.ui.viewmodel.HomeViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleUiEvent
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiEvent
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.bakasu.bakasu.ui.viewmodel.SulogLoading
import org.bakasu.bakasu.ui.viewmodel.SulogUiAction
import org.bakasu.bakasu.ui.viewmodel.SulogUiEvent
import org.bakasu.bakasu.ui.viewmodel.SulogViewModel
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiAction
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiState
import org.bakasu.bakasu.ui.viewmodel.SuperUserViewModel
import org.bakasu.bakasu.ui.viewmodel.TemplateUiAction
import org.bakasu.bakasu.ui.viewmodel.TemplateViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerScreenViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiAction
import org.bakasu.bakasu.ui.viewmodel.WearLinkViewModel
import org.bakasu.bakasu.ui.viewmodel.WearPreferences
import org.bakasu.bakasu.ui.viewmodel.WearPreferencesViewModel
import org.bakasu.bakasu.ui.wear.component.LocalWearPanelPull
import org.bakasu.bakasu.ui.wear.component.LocalWearToast
import org.bakasu.bakasu.ui.wear.component.WearAnimatedPage
import org.bakasu.bakasu.ui.wear.component.WearBackground
import org.bakasu.bakasu.ui.wear.component.WearDialogIcon
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearErrorDialog
import org.bakasu.bakasu.ui.wear.component.WearHorizontalPageIndicator
import org.bakasu.bakasu.ui.wear.component.WearHorizontalPager
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadingScreen
import org.bakasu.bakasu.ui.wear.component.WearMessageDialog
import org.bakasu.bakasu.ui.wear.component.WearOperationsBackHandler
import org.bakasu.bakasu.ui.wear.component.WearOperationsHintOverlay
import org.bakasu.bakasu.ui.wear.component.WearOperationsHintRegistry
import org.bakasu.bakasu.ui.wear.component.WearOperationsHintSpace
import org.bakasu.bakasu.ui.wear.component.WearOperationsHost
import org.bakasu.bakasu.ui.wear.component.WearSearchPage
import org.bakasu.bakasu.ui.wear.component.WearSwipeToDismissBox
import org.bakasu.bakasu.ui.wear.component.WearTimeText
import org.bakasu.bakasu.ui.wear.component.WearTimeTitleLayout
import org.bakasu.bakasu.ui.wear.component.isAtWearListStart
import org.bakasu.bakasu.ui.wear.component.rememberWearOperationsSceneStrategy
import org.bakasu.bakasu.ui.wear.screen.flash.WearAk3InstallPage
import org.bakasu.bakasu.ui.wear.screen.flash.WearFlashPage
import org.bakasu.bakasu.ui.wear.screen.flash.WearInstallPage
import org.bakasu.bakasu.ui.wear.screen.flash.WearKernelFlashPage
import org.bakasu.bakasu.ui.wear.screen.flash.WearLkmInstallPage
import org.bakasu.bakasu.ui.wear.screen.logs.WearBugreportPage
import org.bakasu.bakasu.ui.wear.screen.logs.WearLogEntryPage
import org.bakasu.bakasu.ui.wear.screen.logs.WearLogOptionsPage
import org.bakasu.bakasu.ui.wear.screen.logs.WearLogsPage
import org.bakasu.bakasu.ui.wear.screen.main.WearHomePage
import org.bakasu.bakasu.ui.wear.screen.main.WearHomeStatusInfoPage
import org.bakasu.bakasu.ui.wear.screen.main.WearHomeVersionInfoPage
import org.bakasu.bakasu.ui.wear.screen.main.WearModulesPage
import org.bakasu.bakasu.ui.wear.screen.main.WearSettingsPage
import org.bakasu.bakasu.ui.wear.screen.main.WearSuperUserPage
import org.bakasu.bakasu.ui.wear.screen.module.WearAddRepositoryPage
import org.bakasu.bakasu.ui.wear.screen.module.WearAffectedAppsPage
import org.bakasu.bakasu.ui.wear.screen.module.WearAppDetail
import org.bakasu.bakasu.ui.wear.screen.module.WearAppProfileCustomRoute
import org.bakasu.bakasu.ui.wear.screen.module.WearAppProfileModeRoute
import org.bakasu.bakasu.ui.wear.screen.module.WearAppProfileTemplateChoiceRoute
import org.bakasu.bakasu.ui.wear.screen.module.WearDownloadDetailPage
import org.bakasu.bakasu.ui.wear.screen.module.WearDownloadsPage
import org.bakasu.bakasu.ui.wear.screen.module.WearExecuteModulePage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleChangelogPage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleDetail
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleDownloadPage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleInstallConfirmDialog
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleRepoPage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleRepoSearchPage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleRepoSortPage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleShortcutAddPage
import org.bakasu.bakasu.ui.wear.screen.module.WearModuleUpdatePage
import org.bakasu.bakasu.ui.wear.screen.module.WearOnlineModulePage
import org.bakasu.bakasu.ui.wear.screen.module.WearOnlineModuleSectionPage
import org.bakasu.bakasu.ui.wear.screen.module.WearRepositorySourcePage
import org.bakasu.bakasu.ui.wear.screen.module.WearRepositorySourcesPage
import org.bakasu.bakasu.ui.wear.screen.module.WearSelectionPage
import org.bakasu.bakasu.ui.wear.screen.module.WearTemplateEditor
import org.bakasu.bakasu.ui.wear.screen.module.WearTemplatePage
import org.bakasu.bakasu.ui.wear.screen.module.finishTemplateChoice
import org.bakasu.bakasu.ui.wear.screen.module.rememberWearModuleInstaller
import org.bakasu.bakasu.ui.wear.screen.module.rememberWearRepositoryLoading
import org.bakasu.bakasu.ui.wear.screen.module.rememberWearTemplateLoading
import org.bakasu.bakasu.ui.wear.screen.profile.WearAllowlistBackupPage
import org.bakasu.bakasu.ui.wear.screen.search.WearAppSearchResults
import org.bakasu.bakasu.ui.wear.screen.search.WearModuleSearchResults
import org.bakasu.bakasu.ui.wear.screen.settings.WearAboutDetail
import org.bakasu.bakasu.ui.wear.screen.settings.WearAddUmountPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearColorPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearCustomColorPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearDpiPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearDynamicManagerAppsPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearDynamicManagerManualPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearDynamicManagerPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearLicenseDetailPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearLicensePage
import org.bakasu.bakasu.ui.wear.screen.settings.WearUmountPage
import org.bakasu.bakasu.ui.wear.screen.settings.WearUninstallPage
import org.bakasu.bakasu.ui.wear.screen.settings.toWearColorHsv
import org.bakasu.bakasu.ui.wear.screen.susfs.WearSuSFSPage
import org.bakasu.bakasu.ui.wear.screen.webui.WearBrowserPage
import org.bakasu.bakasu.ui.wear.screen.webui.WearLinkHost
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val HOME = 0
private const val SUPERUSER = 1
private const val MODULES = 2
private const val SETTINGS = 3

private var initialListsRequested = false

@Composable
fun WearManagerScreen(intentChannel: ReceiveChannel<Intent>) {
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val toast = LocalWearToast.current
    // Activity-scoped models outlive individual navigation entries.
    val homeViewModel = koinViewModel<HomeViewModel>()
    val superUserViewModel = koinViewModel<SuperUserViewModel>()
    val moduleViewModel = koinViewModel<ModuleViewModel>()
    val shortcuts = koinInject<WearModuleShortcutRepository>()
    // Shared by the repository list and its search page, which are separate routes.
    val moduleRepoViewModel = koinViewModel<ModuleRepoViewModel>()
    val umountViewModel = koinViewModel<UmountManagerScreenViewModel>()
    val umount by umountViewModel.state.collectAsStateWithLifecycle()
    val templateViewModel = koinViewModel<TemplateViewModel>()
    val templates by templateViewModel.uiState.collectAsStateWithLifecycle()
    val importTemplates = rememberTemplateImport(templateViewModel) { toast.show(it) }
    val sulogViewModel = koinViewModel<SulogViewModel>()
    val dynamicManagerViewModel = koinViewModel<DynamicManagerViewModel>()
    val settingsViewModel = koinViewModel<SettingsViewModel>()
    val preferenceViewModel = koinViewModel<WearPreferencesViewModel>()
    val linkViewModel = koinViewModel<WearLinkViewModel>()
    val linkLoading by linkViewModel.loading.collectAsStateWithLifecycle()
    val linkTransfer by linkViewModel.transfer.collectAsStateWithLifecycle()
    val linkPermissionRequest by linkViewModel.permissionRequest.collectAsStateWithLifecycle()
    val showLinkLoading = linkLoading && linkTransfer == null && linkPermissionRequest == null
    val themeConfig = koinInject<SharedThemeConfig>()
    val preferences by preferenceViewModel.state.collectAsStateWithLifecycle()
    var mainTitle by rememberSaveable { mutableIntStateOf(R.string.home) }
    val home by homeViewModel.uiState.collectAsStateWithLifecycle()
    val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
    val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
    val resolveInstalledModuleIcons = koinInject<ResolveInstalledModuleIconUseCase>()
    val moduleIcons by remember(resolveInstalledModuleIcons) { resolveInstalledModuleIcons() }.collectAsStateWithLifecycle(emptyMap())
    val findModuleUpdateSource = koinInject<FindModuleUpdateSourceUseCase>()
    val logs by sulogViewModel.uiState.collectAsStateWithLifecycle()
    val catalog by moduleRepoViewModel.state.collectAsStateWithLifecycle()
    val dynamicManager by dynamicManagerViewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()

    var settingsError by remember { mutableStateOf<String?>(null) }
    var settingsMessageResource by remember { mutableStateOf<Pair<Int, Int?>?>(null) }
    var logError by remember { mutableStateOf<String?>(null) }
    var colorDraft by rememberSaveable { mutableStateOf<FloatArray?>(null) }
    val operationFailedText = stringResource(R.string.operation_failed)
    val rebootToApplyText = stringResource(R.string.reboot_to_apply)
    val failedEnable = stringResource(R.string.module_failed_to_enable)
    val failedDisable = stringResource(R.string.module_failed_to_disable)
    val failedUninstall = stringResource(R.string.module_uninstall_failed)

    // Settings feedback belongs to the page that caused it; navigating clears it.
    fun clearSettingsFeedback() {
        settingsError = null
        settingsMessageResource = null
    }
    val navigator = rememberWearNavigator(
        onChange = {
            clearSettingsFeedback()
            linkViewModel.onNavigation()
        },
        onLeave = { if (it == WearRoute.ModuleRepo) moduleRepoViewModel.dispatch(ModuleRepoUiAction.Search("")) },
        onExit = { activity?.finish() },
    )
    // Navigation 3 invokes onPop only after a removed entry finishes its exit composition.
    val searchCleanup = NavEntryDecorator<NavKey>(onPop = { key ->
        when (key) {
            WearRoute.AppSearchResults.toString() -> superUserViewModel.dispatch(SuperUserUiAction.Search(""))
            WearRoute.ModuleSearchResults.toString() -> moduleViewModel.dispatch(ModuleUiAction.Search(""))
            WearRoute.ModuleRepoSearchResults.toString() -> moduleRepoViewModel.dispatch(ModuleRepoUiAction.Search(""))
            WearRoute.LogSearchResults.toString() -> sulogViewModel.dispatch(SulogUiAction.Search(""))
            WearRoute.TemplateSearchResults.toString() -> templateViewModel.dispatch(TemplateUiAction.Search(""))
            WearRoute.DynamicManagerSearchResults.toString() -> dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Search(""))
            else -> Unit
        }
    }) { entry -> entry.Content() }
    fun open(route: WearRoute) {
        if (navigator.top != route) {
            when (route) {
                WearRoute.Logs -> {
                    logError = null
                    sulogViewModel.dispatch(SulogUiAction.LoadPage)
                }

                WearRoute.DynamicManagerApps -> dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Search(""))

                WearRoute.CustomColor -> colorDraft = null

                else -> Unit
            }
        }
        navigator.open(route)
    }
    var templateBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var browserBack by remember { mutableStateOf<Pair<WearRoute.Browser, () -> Unit>?>(null) }
    fun back() {
        if (navigator.top is WearRoute.Browser && browserBack?.first == navigator.top) {
            browserBack?.second?.invoke()
            return
        }
        if (navigator.top is WearRoute.TemplateEditor && templateBack != null) templateBack?.invoke() else navigator.back()
    }
    val repositoryPageLoading = rememberWearRepositoryLoading(WearRoute.ModuleRepo in navigator.backStack, catalog.repositoryUrl) { moduleRepoViewModel.refresh() }
    val templateRoute = navigator.backStack.firstOrNull {
        it == WearRoute.Templates || it is WearRoute.AppProfileTemplateChoice || it is WearRoute.AppProfileCustom
    } as WearRoute?
    val templateLoading = rememberWearTemplateLoading(templateRoute) { templateViewModel.fetchTemplates() }
    val umountOpen = WearRoute.Umount in navigator.backStack
    LaunchedEffect(umountOpen) {
        if (umountOpen) umountViewModel.dispatch(UmountManagerUiAction.Refresh())
    }
    val operationsOnTop = navigator.top is WearRoute.Operations
    val appSearchInput = { open(WearRoute.AppSearch) }
    val moduleSearchInput = { open(WearRoute.ModuleSearch) }
    val logSearchInput = { open(WearRoute.LogSearch) }

    val installer = rememberWearModuleInstaller(navigator, onPickFailed = { toast.show(operationFailedText) }) {
        moduleViewModel.dispatch(ModuleUiAction.MarkNeedRefresh)
        moduleViewModel.dispatch(ModuleUiAction.Refresh())
        homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
    }
    val dispatchSettings: (SettingsUiAction) -> Unit = {
        clearSettingsFeedback()
        settingsViewModel.dispatch(it)
    }
    val settingsNotice = settingsMessageResource?.let { (id, arg) ->
        if (arg == null) stringResource(id) else stringResource(id, arg)
    }
    WearMessageDialog(
        message = settingsNotice,
        title = stringResource(R.string.settings),
        onDismiss = { clearSettingsFeedback() },
        icon = { WearDialogIcon(Icons.Rounded.Info) },
    )

    LaunchedEffect(home.isInitialDataLoaded, home.systemStatus.isFullFeatured, home.systemInfo.susfsEnabled, home.systemStatus.isRootAvailable) {
        navigator.closeUnavailable(home)
    }
    // A restored detail or search route can be visible without composing the main pager.
    // Wait here for readiness once, independently of the visible navigation entry or resume.
    LaunchedEffect(Unit) {
        homeViewModel.uiState.first { it.isInitialDataLoaded && it.systemStatus.isFullFeatured }
        if (initialListsRequested) return@LaunchedEffect
        initialListsRequested = true
        superUserViewModel.dispatch(SuperUserUiAction.LoadInitialData)
        moduleViewModel.dispatch(ModuleUiAction.LoadInitialData)
    }
    val logsActive = navigator.backStack.any { it == WearRoute.Logs || it == WearRoute.LogSearchResults }
    LaunchedEffect(sulogViewModel, logsActive) {
        if (logsActive) sulogViewModel.dispatch(SulogUiAction.LoadInitialData)
    }
    val logsVisible = navigator.top == WearRoute.Logs || navigator.top == WearRoute.LogSearchResults || navigator.top == WearRoute.LogOptions
    ActivityResumeEffect(sulogViewModel, logsVisible) {
        if (logsVisible) sulogViewModel.dispatch(SulogUiAction.RefreshLatest)
    }
    LaunchedEffect(sulogViewModel) {
        sulogViewModel.events.collect { event ->
            when (event) {
                is SulogUiEvent.Error -> {
                    val message = event.message.ifBlank { operationFailedText }
                    if (navigator.top == WearRoute.LogOptions) toast.show(message) else logError = message
                }

                SulogUiEvent.Enabled -> settingsViewModel.dispatch(SettingsUiAction.LoadFeatureSettings)
            }
        }
    }
    val dynamicManagerActive = navigator.backStack.any { it is DynamicManagerRoute }
    val dynamicManagerSucceeded = stringResource(R.string.dynamic_manager_set_success)
    val dynamicManagerCleared = stringResource(R.string.dynamic_manager_disabled_success)
    val dynamicManagerSetFailed = stringResource(R.string.dynamic_manager_set_failed)
    val dynamicManagerClearFailed = stringResource(R.string.dynamic_manager_clear_failed)
    LaunchedEffect(dynamicManagerActive, dynamicManagerViewModel) {
        if (dynamicManagerActive) {
            dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Load)
            dynamicManagerViewModel.events.collect { event ->
                if (event is DynamicManagerUiEvent.OperationCompleted) {
                    toast.show(
                        when (event.operation) {
                            DynamicManagerOperation.Set -> if (event.success) dynamicManagerSucceeded else dynamicManagerSetFailed
                            DynamicManagerOperation.Clear -> if (event.success) dynamicManagerCleared else dynamicManagerClearFailed
                        },
                    )
                    if (event.success) homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
                }
            }
        }
    }
    LaunchedEffect(homeViewModel, toast) {
        homeViewModel.events.collect { event ->
            if (event is HomeUiEvent.Error && event.message.isNotBlank()) toast.show(event.message)
        }
    }
    LaunchedEffect(moduleViewModel, rebootToApplyText, failedEnable, failedDisable, failedUninstall) {
        moduleViewModel.events.collect { event ->
            when (event) {
                is ModuleUiEvent.Error -> toast.show(event.message)

                ModuleUiEvent.RefreshCompleted -> Unit

                ModuleUiEvent.LocalNetworkPermissionRequired -> Unit

                is ModuleUiEvent.EnabledChanged -> {
                    if (event.successful) {
                        moduleViewModel.dispatch(ModuleUiAction.Refresh())
                        toast.show(rebootToApplyText)
                        return@collect
                    }
                    val moduleName = moduleViewModel.uiState.value.moduleList
                        .find { it.dirId == event.moduleId }
                        ?.name ?: event.moduleId
                    val message = if (event.enabled) failedEnable else failedDisable
                    toast.show(message.format(moduleName))
                }

                is ModuleUiEvent.RemovedChanged -> {
                    if (event.successful) {
                        val module = moduleViewModel.uiState.value.moduleList.firstOrNull { it.dirId == event.moduleId }
                        moduleViewModel.dispatch(ModuleUiAction.Refresh())
                        if (event.removed) {
                            val cleaned = module == null || shortcuts.deleteAll(module.id)
                            toast.show(if (cleaned) rebootToApplyText else operationFailedText)
                        }
                        return@collect
                    }
                    val moduleName = moduleViewModel.uiState.value.moduleList
                        .find { it.dirId == event.moduleId }
                        ?.name ?: event.moduleId
                    toast.show(failedUninstall.format(moduleName))
                }
            }
        }
    }
    LaunchedEffect(settingsViewModel, resources) {
        settingsViewModel.events.collect { event ->
            when (event) {
                is SettingsUiEvent.Error -> {
                    settingsError = event.message
                    settingsMessageResource = null
                }

                is SettingsUiEvent.Message -> {
                    settingsError = null
                    settingsMessageResource = null
                    val message = if (event.formatArg == null) resources.getString(event.stringResource) else resources.getString(event.stringResource, event.formatArg)
                    when (event.stringResource) {
                        R.string.wear_theme_color_applied -> {
                            toast.show(message)
                            if (navigator.top == WearRoute.CustomColor || navigator.top == WearRoute.Color) back()
                        }

                        R.string.dpi_applied_success,
                        R.string.icon_switched,
                        R.string.background_set_success,
                        R.string.background_removed,
                        R.string.settings_selinux_hide_reboot_required,
                        ->
                            toast.show(message)

                        R.string.background_crop_failed, R.string.settings_selinux_hide_failed -> toast.show(message)

                        else -> settingsMessageResource = event.stringResource to event.formatArg
                    }
                }

                SettingsUiEvent.RestartActivity -> activity?.recreate()
            }
        }
    }

    WearErrorDialog(settingsError?.ifBlank { operationFailedText }) { clearSettingsFeedback() }
    WearModuleInstallConfirmDialog(installer) { toast.show(operationFailedText) }
    // Keep launch actions queued until the root-dependent navigation has its initial state.
    if (home.isInitialDataLoaded) {
        WearIntentDispatcher(intentChannel, navigator, installer)
    }
    val viewModelStores = rememberViewModelStoreProvider()
    // The main menu's reveal drives both the page indicator and the pull-down hint in the title.
    val mainPanelPull = remember { mutableFloatStateOf(0f) }
    // 0 when the current main page has no operations menu or is scrolled away from the top;
    // the pager interpolates the target and
    // the tween smooths the snap at the end of a fling so the hint leaves in one motion.
    val mainHintTarget = remember { mutableFloatStateOf(0f) }
    // The pager blends between pages and navigation opens details, so both feed one animated value:
    // leaving a page with a menu (by swipe or by opening a detail) collapses the hint in one motion.
    val mainRoute = navigator.top ?: WearRoute.Main
    val hintRegistry = remember { WearOperationsHintRegistry() }
    val activeHint = hintRegistry[navigator.contentTop]
    val rootScreenActive = androidx.wear.compose.foundation.LocalScreenIsActive.current
    val hintTarget = when {
        !rootScreenActive || mainRoute is WearRoute.Operations -> 0f
        mainRoute == WearRoute.Main -> mainHintTarget.floatValue
        activeHint?.state?.visible == true && home.systemStatus.isFullFeatured -> 1f
        else -> 0f
    }
    val mainHintAmount by animateFloatAsState(
        targetValue = hintTarget,
        animationSpec = tween(240, easing = LinearEasing),
        label = "wear-hint-amount",
    )
    val mainTitleText = stringResource(mainRoute.titleResource(mainTitle))
    WearTimeTitleLayout(navigator.top to mainTitle) {
        AppScaffold(
            timeText = {
                Box(Modifier.offset(y = WearOperationsHintSpace * mainHintAmount)) { WearTimeText(mainTitleText) }
            },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(Modifier.fillMaxSize()) {
                // Keep the scene background opaque for predictive-back scrims. Each navigation entry
                // renders its own selected backdrop inside the animated scene.
                val hostScheme = MaterialTheme.colorScheme
                MaterialTheme(colorScheme = hostScheme) {
                    NavDisplay(
                        modifier = Modifier.fillMaxSize(),
                        backStack = navigator.backStack.filterNot { it is WearRoute.Operations },
                        onBack = { back() },
                        sceneStrategies = listOf(rememberWearOperationsSceneStrategy(isUserSwipeEnabled = Build.VERSION.SDK_INT >= 36 || settings.enableSwipeDismiss && navigator.top !is WearRoute.Browser && !operationsOnTop)),
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(viewModelStores),
                            PageBaseDecorator,
                            searchCleanup,
                        ),
                        entryProvider = withPageTransitions(
                            entryProvider {
                                entry<WearRoute.Main> {
                                    WearMainPages(
                                        home = home,
                                        superuser = superuser,
                                        modules = modules,
                                        moduleIcons = moduleIcons,
                                        settings = settings,
                                        preferences = preferences,
                                        onHome = homeViewModel::dispatch,
                                        onSuperUser = superUserViewModel::dispatch,
                                        onModule = moduleViewModel::dispatch,
                                        onSettings = dispatchSettings,
                                        onOpen = ::open,
                                        onInstall = {
                                            open(if (home.canOpenPatchDirectly()) WearRoute.LkmInstall else WearRoute.KernelInstall)
                                        },
                                        onTitleChange = { mainTitle = it },
                                        hintTarget = mainHintTarget,
                                        onWebUi = { linkViewModel.openWebUi(it.dirId, it.name) },
                                    )
                                }
                                entry<WearRoute.Module> { route ->
                                    WearModuleDetail(
                                        module = modules.moduleList.firstOrNull { it.id == route.id },
                                        artwork = moduleIcons[route.id],
                                        onBack = ::back,
                                        onEnabledChange = { id, enabled -> moduleViewModel.dispatch(ModuleUiAction.SetEnabled(id, enabled)) },
                                        onRemove = { id, removed -> moduleViewModel.dispatch(ModuleUiAction.SetRemoved(id, removed)) },
                                        onWebUi = { linkViewModel.openWebUi(it.dirId, it.name) },
                                        onExecute = { open(WearRoute.ModuleAction(it.dirId)) },
                                        onAddShortcut = { module, type -> open(WearRoute.ModuleShortcutAdd(module.id, type)) },
                                        onUpdate = { open(WearRoute.ModuleUpdate(it.id)) },
                                        removalPending = modules.moduleList.firstOrNull { it.id == route.id }?.dirId in modules.pendingRemovals,
                                    )
                                }
                                entry<WearRoute.ModuleShortcutAdd> { route ->
                                    val module = modules.moduleList.firstOrNull { it.id == route.id }
                                    if (module != null) {
                                        WearModuleShortcutAddPage(module, route, ::back)
                                    } else {
                                        WearList(isLoading = modules.isRefreshing, onBack = ::back) { spec ->
                                            item { WearEmptyState(spec, Icons.Rounded.Extension, stringResource(R.string.repo_module_unavailable)) }
                                        }
                                    }
                                }
                                entry<WearRoute.ModuleAction> { route ->
                                    WearExecuteModulePage(route.id, ::back) { moduleViewModel.dispatch(ModuleUiAction.Refresh()) }
                                }
                                entry<WearRoute.ModuleUpdate> { route ->
                                    val module = modules.moduleList.firstOrNull { it.id == route.id }
                                    WearModuleUpdatePage(
                                        module,
                                        ::back,
                                        installer::update,
                                        onChangelog = { open(WearRoute.ModuleChangelog(route.id)) },
                                        resolveUpdate = moduleViewModel::resolveUpdate,
                                        canInstallUpdate = moduleViewModel::canInstallUpdate,
                                        removalPending = module?.dirId in modules.pendingRemovals,
                                        findSource = { module ->
                                            module.moduleUpdate?.let { findModuleUpdateSource(module.id, module.updateJson, it.zipUrl) }
                                        },
                                    )
                                }
                                entry<WearRoute.ModuleChangelog> { route ->
                                    WearModuleChangelogPage(modules.moduleList.firstOrNull { it.id == route.id }, ::back)
                                }
                                entry<WearRoute.ModuleInstall> { route ->
                                    WearFlashPage(FlashOperation.Module(route.uri), ::back, installer.onInstalled)
                                }
                                entry<WearRoute.ModuleRepo> {
                                    WearModuleRepoPage(
                                        moduleRepoViewModel,
                                        ::back,
                                        { open(WearRoute.Operations(WearOperationsPage.Repository)) },
                                        hasOperationsPanel = true,
                                        isPageLoading = repositoryPageLoading,
                                    ) { open(WearRoute.OnlineModule(it.moduleId, it.repositoryUrl)) }
                                }
                                entry<WearRoute.ModuleRepoSearch> {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.ModuleRepoSearch)
                                        WearModuleRepoSearchPage(moduleRepoViewModel, ::back, onSubmit = {
                                            submission.submit(WearRoute.ModuleRepoSearchResults, it) { query -> moduleRepoViewModel.dispatch(ModuleRepoUiAction.Search(query)) }
                                        }) { open(WearRoute.ModuleRepoSort) }
                                    }
                                }
                                entry<WearRoute.ModuleRepoSearchResults>(clazzContentKey = { it.toString() }) {
                                    WearModuleRepoPage(
                                        moduleRepoViewModel,
                                        ::back,
                                        onOpenPanel = null,
                                        onEditSearch = { open(WearRoute.ModuleRepoSearch) },
                                        isPageLoading = repositoryPageLoading,
                                    ) { open(WearRoute.OnlineModule(it.moduleId, it.repositoryUrl)) }
                                }
                                entry<WearRoute.OnlineModule> { route ->
                                    WearOnlineModulePage(
                                        route.id,
                                        route.repositoryUrl,
                                        ::back,
                                        linkViewModel::open,
                                        { open(WearRoute.OnlineModuleSection(route.id, route.repositoryUrl, it)) },
                                        installer,
                                    )
                                }
                                entry<WearRoute.OnlineModuleSection> { route ->
                                    WearOnlineModuleSectionPage(route.id, route.repositoryUrl, route.section, ::back, installer)
                                }
                                entry<WearRoute.OnlineModuleDownload> { route ->
                                    WearModuleDownloadPage(route) { uri ->
                                        installer.downloaded(route, uri, moduleViewModel::canInstallUpdate) {
                                            toast.show(resources.getString(R.string.repo_update_unverifiable))
                                        }
                                    }
                                }
                                entry<WearRoute.ModuleSort> {
                                    WearModulePanel(modules, ::back, moduleViewModel::dispatch)
                                }
                                entry<WearRoute.ModuleRepoSort> {
                                    WearModuleRepoSortPage(moduleRepoViewModel, ::back)
                                }
                                entry<WearRoute.Downloads> {
                                    WearDownloadsPage(::back, ::open)
                                }
                                entry<WearRoute.Download> { route ->
                                    WearDownloadDetailPage(route, ::back, installer::confirm)
                                }
                                entry<WearRoute.RepositorySources> {
                                    WearRepositorySourcesPage(::back, { open(WearRoute.AddRepository) }) { open(WearRoute.RepositorySource(it)) }
                                }
                                entry<WearRoute.AddRepository> {
                                    WearAddRepositoryPage(::back)
                                }
                                entry<WearRoute.RepositorySource> { route ->
                                    val catalog by moduleRepoViewModel.state.collectAsStateWithLifecycle()
                                    WearRepositorySourcePage(route.url, catalog.repositoryUrl, ::back) { url ->
                                        moduleRepoViewModel.selectRepository(url)
                                        back()
                                        back()
                                    }
                                }
                                entry<WearRoute.ModuleSearch> {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.ModuleSearch)
                                        WearSearchPage(stringResource(R.string.search_modules), "installed-modules", modules.search, ::back, onAdvanced = { open(WearRoute.ModuleSort) }) {
                                            submission.submit(WearRoute.ModuleSearchResults, it) { query ->
                                                moduleViewModel.dispatch(ModuleUiAction.Search(query))
                                            }
                                        }
                                    }
                                }
                                entry<WearRoute.ModuleSearchResults>(clazzContentKey = { it.toString() }) {
                                    WearModuleSearchResults(
                                        modules,
                                        onEdit = moduleSearchInput,
                                        onWebUi = { linkViewModel.openWebUi(it.dirId, it.name) },
                                        onExecute = { open(WearRoute.ModuleAction(it.dirId)) },
                                        onAddShortcut = { module, type -> open(WearRoute.ModuleShortcutAdd(module.id, type)) },
                                        moduleIcons = moduleIcons,
                                        onModuleClick = { open(WearRoute.Module(it)) },
                                        onBack = ::back,
                                    )
                                }
                                // Saved profiles already flow into the app list through ProfileRepository.
                                entry<WearRoute.App> { route ->
                                    val group = superuser.appGroupList.firstOrNull {
                                        it.uid == route.uid && it.profileKey == route.packageName
                                    }
                                    WearAppDetail(
                                        group = group,
                                        isManager = group?.uid?.let { it in superuser.managerUids } == true,
                                        onBack = ::back,
                                        onOpen = ::open,
                                    )
                                }
                                entry<WearRoute.AffectedApps> { route ->
                                    WearAffectedAppsPage(route.uid, route.packageName, onBack = ::back)
                                }
                                entry<WearRoute.AppProfileMode> { route ->
                                    WearAppProfileModeRoute(
                                        route.uid,
                                        route.packageName,
                                        superuser.appGroupList.firstOrNull {
                                            it.uid == route.uid && it.profileKey == route.packageName
                                        }?.mainApp?.label ?: route.packageName,
                                        // A save may finish after Back has already started closing this page.
                                        onBack = { if (navigator.top == route) back() },
                                        onOpen = { destination -> if (navigator.top == route) open(destination) },
                                    )
                                }
                                entry<WearRoute.AppProfileTemplateChoice> { route ->
                                    WearAppProfileTemplateChoiceRoute(
                                        route.uid,
                                        route.packageName,
                                        onBack = { if (navigator.top == route) back() },
                                        onViewTemplate = { if (navigator.top == route) open(WearRoute.TemplateEditor(it, true, false)) },
                                        templateViewModel = templateViewModel,
                                        isPageLoading = templateLoading.loading,
                                        isManualRefreshing = templateLoading.refreshing,
                                        onOpenPanel = { open(WearRoute.Operations(WearOperationsPage.TemplateChoice)) },
                                    )
                                }
                                entry<WearRoute.AppProfileTemplateSearch> { route ->
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, route)
                                        WearSearchPage(stringResource(WearR.string.wear_template_search), "profile-templates", route.query, ::back) {
                                            submission.submit(WearRoute.AppProfileTemplateResults(route.uid, route.packageName, it.trim()), it)
                                        }
                                    }
                                }
                                entry<WearRoute.AppProfileTemplateResults> { route ->
                                    WearAppProfileTemplateChoiceRoute(
                                        route.uid,
                                        route.packageName,
                                        onBack = { if (navigator.top == route) back() },
                                        onViewTemplate = { if (navigator.top == route) open(WearRoute.TemplateEditor(it, true, false)) },
                                        templateViewModel = templateViewModel,
                                        isPageLoading = templateLoading.loading,
                                        isManualRefreshing = templateLoading.refreshing,
                                        onOpenPanel = null,
                                        onEditSearch = { open(WearRoute.AppProfileTemplateSearch(route.uid, route.packageName, route.query)) },
                                        query = route.query,
                                        onSaved = { navigator.finishTemplateChoice(route) },
                                    )
                                }
                                entry<WearRoute.AppProfileCustom> { route ->
                                    WearAppProfileCustomRoute(
                                        route.uid,
                                        route.packageName,
                                        superuser.appGroupList.firstOrNull {
                                            it.uid == route.uid && it.profileKey == route.packageName
                                        }?.mainApp?.label ?: route.packageName,
                                        onBack = ::back,
                                        templates = templates,
                                        onOpen = ::open,
                                        onNonRootProfile = {
                                            if (navigator.top == route) {
                                                back()
                                                if (navigator.top == WearRoute.AppProfileMode(route.uid, route.packageName)) back()
                                            }
                                        },
                                    )
                                }
                                entry<WearRoute.AppFilter> {
                                    WearSuperUserPanel(superuser, ::back, superUserViewModel::dispatch)
                                }
                                entry<WearRoute.AppSearch> {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.AppSearch)
                                        WearSearchPage(stringResource(R.string.search_apps), "apps", superuser.search, ::back, onAdvanced = { open(WearRoute.AppFilter) }) {
                                            submission.submit(WearRoute.AppSearchResults, it) { query ->
                                                superUserViewModel.dispatch(SuperUserUiAction.Search(query))
                                            }
                                        }
                                    }
                                }
                                entry<WearRoute.AppSearchResults>(clazzContentKey = { it.toString() }) {
                                    WearAppSearchResults(
                                        superuser,
                                        onEdit = appSearchInput,
                                        onAppClick = { uid, packageName -> open(WearRoute.App(uid, packageName)) },
                                        onBack = ::back,
                                        onRetry = { superUserViewModel.dispatch(SuperUserUiAction.Refresh) },
                                    )
                                }
                                entry<WearRoute.HomeVersionInfo> { WearHomeVersionInfoPage(home, ::back) }
                                entry<WearRoute.HomeStatusInfo> { WearHomeStatusInfoPage(home, ::back) }
                                entry<WearRoute.AllowlistBackup> {
                                    WearAllowlistBackupPage(superUserViewModel, ::back)
                                }
                                entry<WearRoute.Logs> {
                                    WearLogsPage(
                                        state = logs,
                                        loading = sulogViewModel.loading.collectAsStateWithLifecycle().value,
                                        onBack = ::back,
                                        onEnable = {
                                            logError = null
                                            sulogViewModel.dispatch(SulogUiAction.Enable)
                                        },
                                        onOpenPanel = { open(WearRoute.Operations(WearOperationsPage.Logs)) },
                                        onEntry = { open(WearRoute.LogEntry(it.key)) },
                                        error = logError,
                                        hasOperationsPanel = true,
                                    )
                                }
                                entry<WearRoute.LogOptions> {
                                    WearLogOptionsPage(
                                        state = logs,
                                        loading = sulogViewModel.loading.collectAsStateWithLifecycle().value,
                                        onBack = ::back,
                                        onSelectFile = {
                                            logError = null
                                            sulogViewModel.dispatch(SulogUiAction.SelectFile(it))
                                        },
                                        onToggleFilter = { sulogViewModel.dispatch(SulogUiAction.ToggleFilter(it)) },
                                        onClean = {
                                            logError = null
                                            sulogViewModel.dispatch(SulogUiAction.CleanPath(it))
                                        },
                                    )
                                }
                                entry<WearRoute.LogEntry> { route ->
                                    WearLogEntryPage(logs.entries.firstOrNull { it.key == route.key }, ::back)
                                }
                                entry<WearRoute.LogSearch> {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.LogSearch)
                                        WearSearchPage(stringResource(R.string.sulog_search_placeholder), "sulog", logs.searchText, ::back, onAdvanced = { open(WearRoute.LogOptions) }) {
                                            submission.submit(WearRoute.LogSearchResults, it) { query ->
                                                sulogViewModel.dispatch(SulogUiAction.Search(query))
                                            }
                                        }
                                    }
                                }
                                entry<WearRoute.LogSearchResults>(clazzContentKey = { it.toString() }) {
                                    WearLogsPage(
                                        state = logs,
                                        loading = sulogViewModel.loading.collectAsStateWithLifecycle().value,
                                        onBack = ::back,
                                        onEnable = {
                                            logError = null
                                            sulogViewModel.dispatch(SulogUiAction.Enable)
                                        },
                                        onEntry = { open(WearRoute.LogEntry(it.key)) },
                                        onEditSearch = logSearchInput,
                                        error = logError,
                                    )
                                }
                                entry<WearRoute.Settings> { route ->
                                    ActivityResumeEffect(settingsViewModel) {
                                        settingsViewModel.dispatch(SettingsUiAction.LoadFeatureSettings)
                                    }
                                    WearSettingsPage(
                                        settings,
                                        home.systemStatus,
                                        dispatchSettings,
                                        ::open,
                                        ::back,
                                        route.category,
                                        preferences,
                                    )
                                }
                                entry<WearRoute.Selection> { route ->
                                    WearSelectionPage(
                                        route.selection,
                                        settings,
                                        preferences,
                                        preferenceViewModel,
                                        ::back,
                                        dispatchSettings,
                                    )
                                }
                                entry<WearRoute.CustomColor> {
                                    val seed = wearThemeSeedColor(themeConfig)
                                    WearCustomColorPage(
                                        colorDraft ?: remember(seed) { seed.toWearColorHsv() },
                                        settings,
                                        onHsvChange = { colorDraft = it },
                                        onAction = dispatchSettings,
                                        onBack = ::back,
                                    )
                                }
                                entry<WearRoute.Color> {
                                    val seed = wearThemeSeedColor(themeConfig)
                                    WearColorPage(settings, seed, ::back, dispatchSettings, ::open)
                                }
                                entry<WearRoute.Dpi> {
                                    WearDpiPage(settings, ::back, dispatchSettings, ::open, preferences, preferenceViewModel)
                                }
                                entry<WearRoute.Templates> {
                                    WearTemplatePage(
                                        templates.copy(isLoading = templateLoading.loading, isRefreshing = templateLoading.refreshing),
                                        ::back,
                                        { open(WearRoute.Operations(WearOperationsPage.Templates)) },
                                        { id, readOnly, creation -> open(WearRoute.TemplateEditor(id, readOnly, creation)) },
                                        { templateViewModel.dispatch(TemplateUiAction.Delete(it)) },
                                        onRetry = templateLoading::refresh,
                                    )
                                }
                                entry<WearRoute.TemplateSearch> {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.TemplateSearch)
                                        WearSearchPage(stringResource(WearR.string.wear_template_search), "profile-templates", templates.search, ::back) {
                                            submission.submit(WearRoute.TemplateSearchResults, it) { query -> templateViewModel.dispatch(TemplateUiAction.Search(query)) }
                                        }
                                    }
                                }
                                entry<WearRoute.TemplateSearchResults>(clazzContentKey = { it.toString() }) {
                                    WearTemplatePage(
                                        templates.copy(isLoading = templateLoading.loading, isRefreshing = templateLoading.refreshing),
                                        ::back,
                                        null,
                                        { id, readOnly, creation -> open(WearRoute.TemplateEditor(id, readOnly, creation)) },
                                        { templateViewModel.dispatch(TemplateUiAction.Delete(it)) },
                                        onRetry = templateLoading::refresh,
                                        searchResults = true,
                                        onEditSearch = { open(WearRoute.TemplateSearch) },
                                    )
                                }
                                entry<WearRoute.TemplateEditor> { route ->
                                    WearTemplateEditor(route.id, route.readOnly, route.creation, { templateBack = it }, { navigator.back() })
                                }
                                entry<WearRoute.SuSFS> {
                                    WearSuSFSPage(::back)
                                }
                                entry<WearRoute.DynamicManager>(metadata = DynamicManagerTransitions) {
                                    WearDynamicManagerPage(dynamicManager, ::back, ::open) {
                                        dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Clear)
                                    }
                                }
                                entry<WearRoute.DynamicManagerManual>(metadata = DynamicManagerTransitions) {
                                    WearDynamicManagerManualPage(dynamicManager, ::back) { size, hash ->
                                        dynamicManagerViewModel.dispatch(DynamicManagerUiAction.SetManual(size, hash))
                                    }
                                }
                                entry<WearRoute.DynamicManagerApps>(metadata = DynamicManagerTransitions) {
                                    WearDynamicManagerAppsPage(dynamicManager, ::back, { open(WearRoute.Operations(WearOperationsPage.DynamicManagerApps)) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Retry) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Clear) }) {
                                        dynamicManagerViewModel.dispatch(DynamicManagerUiAction.SelectApp(it))
                                    }
                                }
                                entry<WearRoute.DynamicManagerSearch>(metadata = DynamicManagerTransitions) {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.DynamicManagerSearch)
                                        WearSearchPage(stringResource(R.string.search_apps), "dynamic-manager", dynamicManager.search, ::back) {
                                            submission.submit(WearRoute.DynamicManagerSearchResults, it) { query -> dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Search(query)) }
                                        }
                                    }
                                }
                                entry<WearRoute.DynamicManagerSearchResults>(clazzContentKey = { it.toString() }, metadata = DynamicManagerTransitions) {
                                    WearDynamicManagerAppsPage(dynamicManager, ::back, { open(WearRoute.Operations(WearOperationsPage.DynamicManagerApps)) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Retry) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Clear) }) {
                                        dynamicManagerViewModel.dispatch(DynamicManagerUiAction.SelectApp(it))
                                    }
                                }
                                entry<WearRoute.AddUmount> { WearAddUmountPage(::back, umountViewModel) }
                                entry<WearRoute.Umount> {
                                    WearUmountPage(umountViewModel, ::back, { open(WearRoute.Operations(WearOperationsPage.Umount)) })
                                }
                                entry<WearRoute.UmountSearch> {
                                    key(navigator.searchInputVisit) {
                                        val submission = rememberWearSearchSubmission(navigator, WearRoute.UmountSearch)
                                        val query = navigator.backStack.filterIsInstance<WearRoute.UmountSearchResults>().lastOrNull()?.query.orEmpty()
                                        WearSearchPage(stringResource(WearR.string.wear_search_umount_paths), "umount", query, ::back) { input ->
                                            submission.submit(WearRoute.UmountSearchResults(input.trim()), input)
                                        }
                                    }
                                }
                                entry<WearRoute.UmountSearchResults> { route ->
                                    WearUmountPage(umountViewModel, ::back, null, route.query, onEditSearch = { open(WearRoute.UmountSearch) })
                                }
                                entry<WearRoute.Uninstall> {
                                    WearUninstallPage(::back) { restore -> open(WearRoute.UninstallFlash(restore)) }
                                }
                                entry<WearRoute.UninstallFlash> { route ->
                                    WearFlashPage(if (route.restore) FlashOperation.Restore else FlashOperation.Uninstall, ::back) {
                                        homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
                                    }
                                }
                                entry<WearRoute.KernelInstall> {
                                    WearInstallPage(::back, ::open) {
                                        if (navigator.top == WearRoute.KernelInstall) navigator.replace(WearRoute.LkmInstall)
                                    }
                                }
                                entry<WearRoute.LkmInstall> {
                                    WearLkmInstallPage(::back, ::open)
                                }
                                entry<WearRoute.Ak3Install> { route ->
                                    WearAk3InstallPage(::back, ::open, route.uri)
                                }
                                entry<WearRoute.BootFlash> { route ->
                                    WearFlashPage(route.toOperation(), ::back) {
                                        homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
                                    }
                                }
                                entry<WearRoute.KernelFlash> { route ->
                                    WearKernelFlashPage(route.uri, route.slot, route.skipKsud, ::back)
                                }
                                entry<WearRoute.Reboot> {
                                    WearRebootPanel(home.systemStatus.isRootAvailable, ::back) {
                                        homeViewModel.dispatch(HomeUiAction.Reboot(it))
                                    }
                                }
                                entry<WearRoute.Bugreport> {
                                    WearBugreportPage(::back)
                                }
                                entry<WearRoute.About> {
                                    WearAboutDetail(
                                        onBack = ::back,
                                        onOpenLink = linkViewModel::open,
                                        onLicenses = { open(WearRoute.Licenses) },
                                    )
                                }
                                entry<WearRoute.Licenses> {
                                    WearLicensePage(::back) { open(WearRoute.LicenseDetail(it)) }
                                }
                                entry<WearRoute.LicenseDetail> { route ->
                                    WearLicenseDetailPage(route.index, ::back, linkViewModel::open)
                                }
                                entry<WearRoute.Browser> { route ->
                                    WearBrowserPage(
                                        route.url,
                                        onBack = { if (navigator.top == route) navigator.back() },
                                        onBackChanged = { handler ->
                                            if (handler != null) browserBack = route to handler
                                            if (handler == null && browserBack?.first == route) browserBack = null
                                        },
                                        onOpened = { linkViewModel.webViewOpened(route.url) },
                                        onUnavailable = {
                                            linkViewModel.navigateWithinLink { back() }
                                            linkViewModel.webViewFailed(route.url)
                                        },
                                    )
                                }
                            },
                            pageContent = { key, content ->
                                val route = key as WearRoute
                                val pageOperations = when (route) {
                                    WearRoute.Main -> when (mainTitle) {
                                        R.string.superuser -> WearOperationsPage.SuperUser
                                        R.string.module -> WearOperationsPage.Modules
                                        R.string.home -> WearOperationsPage.Home
                                        else -> null
                                    }

                                    WearRoute.Logs -> WearOperationsPage.Logs

                                    WearRoute.Umount -> WearOperationsPage.Umount

                                    WearRoute.ModuleRepo -> WearOperationsPage.Repository

                                    WearRoute.DynamicManagerApps, WearRoute.DynamicManagerSearchResults -> WearOperationsPage.DynamicManagerApps

                                    WearRoute.Templates -> WearOperationsPage.Templates

                                    is WearRoute.AppProfileTemplateChoice -> WearOperationsPage.TemplateChoice

                                    else -> null
                                }
                                val menu = pageOperations?.let { navigator.operationsFor(route) }
                                val operationsPage = menu?.page ?: pageOperations
                                // An animation callback may only close the menu that scheduled it.
                                val closeMenu: () -> Unit = { if (menu != null && navigator.top == menu) back() }
                                WearOperationsHost(
                                    menuKey = operationsPage,
                                    menuOpen = menu != null,
                                    menuActive = menu != null && navigator.top == menu,
                                    // Only the main pager shares its reveal with the title hint.
                                    pullState = mainPanelPull.takeIf { route == WearRoute.Main },
                                    hintRegistry = hintRegistry.takeUnless { route == WearRoute.Main },
                                    hintKey = route,
                                    hintActive = route == navigator.contentTop && home.systemStatus.isFullFeatured,
                                    menuContent = { onClosing ->
                                        if (operationsPage != null) {
                                            WearOperationsPanel(
                                                page = operationsPage,
                                                onBack = closeMenu,
                                                onOpen = ::open,
                                                onImportTemplates = importTemplates,
                                                onExportTemplates = { templateViewModel.dispatch(TemplateUiAction.Export) },
                                                onRefresh = if (operationsPage in listOf(WearOperationsPage.Home, WearOperationsPage.Templates)) {
                                                    null
                                                } else {
                                                    {
                                                        when (operationsPage) {
                                                            WearOperationsPage.Home, WearOperationsPage.Templates, WearOperationsPage.SuSFS, WearOperationsPage.SuSFSSection, WearOperationsPage.SuSFSAdd,
                                                            WearOperationsPage.SuSFSUidFilter,
                                                            -> Unit

                                                            WearOperationsPage.DynamicManagerApps -> dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Refresh)

                                                            WearOperationsPage.SuperUser -> superUserViewModel.dispatch(SuperUserUiAction.Refresh)

                                                            WearOperationsPage.Modules -> moduleViewModel.dispatch(ModuleUiAction.Refresh(manual = true))

                                                            WearOperationsPage.Logs -> {
                                                                logError = null
                                                                sulogViewModel.dispatch(SulogUiAction.Refresh)
                                                            }

                                                            WearOperationsPage.Repository -> moduleRepoViewModel.refresh(fromPull = true)

                                                            WearOperationsPage.Umount -> umountViewModel.dispatch(UmountManagerUiAction.Refresh())

                                                            WearOperationsPage.TemplateChoice -> templateLoading.refresh()
                                                        }
                                                    }
                                                },
                                                isRefreshing = when (operationsPage) {
                                                    WearOperationsPage.Templates, WearOperationsPage.SuSFS, WearOperationsPage.SuSFSSection, WearOperationsPage.SuSFSAdd,
                                                    WearOperationsPage.SuSFSUidFilter,
                                                    -> false

                                                    WearOperationsPage.DynamicManagerApps -> dynamicManager.isLoading || dynamicManager.isRefreshing || dynamicManager.isSubmitting

                                                    WearOperationsPage.TemplateChoice -> templateLoading.loading || templateLoading.refreshing

                                                    WearOperationsPage.Home -> home.isRefreshing

                                                    WearOperationsPage.SuperUser -> superuser.isRefreshing

                                                    WearOperationsPage.Modules -> modules.isRefreshing

                                                    WearOperationsPage.Logs -> sulogViewModel.loading.collectAsStateWithLifecycle().value != SulogLoading.NONE || logs.isLoading || logs.isRefreshing || logs.isEnabling

                                                    WearOperationsPage.Repository -> repositoryPageLoading || catalog.isRefreshing

                                                    WearOperationsPage.Umount -> umount.isLoading || umount.isRefreshing
                                                },
                                                onSearch = {
                                                    when (operationsPage) {
                                                        WearOperationsPage.SuperUser -> appSearchInput()

                                                        WearOperationsPage.Modules -> moduleSearchInput()

                                                        WearOperationsPage.Logs -> logSearchInput()

                                                        WearOperationsPage.Home, WearOperationsPage.SuSFS, WearOperationsPage.SuSFSSection, WearOperationsPage.SuSFSAdd,
                                                        WearOperationsPage.SuSFSUidFilter,
                                                        -> Unit

                                                        WearOperationsPage.TemplateChoice -> {
                                                            if (route is WearRoute.AppProfileTemplateChoice) {
                                                                open(WearRoute.AppProfileTemplateSearch(route.uid, route.packageName))
                                                            }
                                                        }

                                                        WearOperationsPage.Templates -> open(WearRoute.TemplateSearch)

                                                        WearOperationsPage.DynamicManagerApps -> open(WearRoute.DynamicManagerSearch)

                                                        WearOperationsPage.Repository -> open(WearRoute.ModuleRepoSearch)

                                                        WearOperationsPage.Umount -> open(WearRoute.UmountSearch)
                                                    }
                                                },
                                                onInstall = installer::pickFile,
                                                rootAvailable = home.systemStatus.isRootAvailable,
                                                fullFeatured = home.systemStatus.isFullFeatured,
                                                susfsAvailable = home.systemInfo.susfsEnabled,
                                                onReboot = { homeViewModel.dispatch(HomeUiAction.Reboot(it)) },
                                                onClosing = {
                                                    onClosing()
                                                },
                                            )
                                        }
                                    },
                                    content = content,
                                )
                            },
                        ),
                    )
                }
                WearOperationsBackHandler(operationsOnTop, blockRightSwipe = true) { back() }
                WearOperationsHintOverlay(
                    mainHintAmount,
                    if (navigator.contentTop == WearRoute.Main) mainPanelPull.floatValue else activeHint?.pull?.floatValue ?: 0f,
                    activeHint?.state?.title ?: mainTitleText,
                )
                WearLinkHost(linkViewModel, showLinkLoading) { url ->
                    linkViewModel.navigateWithinLink { open(WearRoute.Browser(url)) }
                }
            }
        }
    }
}

private val PageBaseDecorator: NavEntryDecorator<NavKey> =
    NavEntryDecorator { entry ->
        val scheme = MaterialTheme.colorScheme
        val pageScheme = remember(scheme) { scheme.copy(background = Color.Black) }
        MaterialTheme(colorScheme = pageScheme) {
            WearBackground {
                entry.Content()
            }
        }
    }

private val WearPageTransitions: Map<String, Any> = if (Build.VERSION.SDK_INT >= 36) {
    val popTransition = (
        scaleIn(initialScale = 0.9f, animationSpec = tween(easing = LinearEasing)) +
            slideInHorizontally(initialOffsetX = { -it / 4 }, animationSpec = tween(easing = LinearEasing)) +
            fadeIn(initialAlpha = 0.5f, animationSpec = tween(easing = LinearEasing))
        ) togetherWith
        (
            slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(easing = LinearEasing)) +
                scaleOut(targetScale = 0.9f, animationSpec = tween(easing = LinearEasing))
            )

    // Keep entry and return in NavDisplay, with inverse endpoints for interruption and cancellation.
    NavDisplay.transitionSpec {
        (
            slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(easing = LinearEasing)) +
                scaleIn(initialScale = 0.9f, animationSpec = tween(easing = LinearEasing))
            ) togetherWith
            (
                scaleOut(targetScale = 0.9f, animationSpec = tween(easing = LinearEasing)) +
                    slideOutHorizontally(targetOffsetX = { -it / 4 }, animationSpec = tween(easing = LinearEasing)) +
                    fadeOut(targetAlpha = 0.5f, animationSpec = tween(easing = LinearEasing))
                )
    } +
        NavDisplay.popTransitionSpec { popTransition } +
        NavDisplay.predictivePopTransitionSpec { popTransition }
} else {
    NavDisplay.transitionSpec {
        (
            slideInHorizontally(initialOffsetX = { it / 2 }, animationSpec = spring(0.8f, 300f)) +
                scaleIn(initialScale = 0.8f, animationSpec = spring(1f, 500f)) +
                fadeIn(animationSpec = spring(1f, 1500f))
            ) togetherWith
            (
                scaleOut(targetScale = 0.85f, animationSpec = spring(1f, 150f)) +
                    slideOutHorizontally(targetOffsetX = { -it / 2 }, animationSpec = spring(0.8f, 200f)) +
                    fadeOut(targetAlpha = 0f, animationSpec = spring(1f, 1400f))
                )
    }
}

private val DynamicManagerTransitions: Map<String, Any> = if (Build.VERSION.SDK_INT >= 36) {
    NavDisplay.transitionSpec {
        (
            slideInHorizontally(initialOffsetX = { it / 4 }, animationSpec = tween(180)) +
                fadeIn(animationSpec = tween(180))
            ) togetherWith ExitTransition.None
    }
} else {
    emptyMap()
}

/** Applies default transitions while preserving entry overrides, saveable state and ViewModel scopes. */
internal fun <T : Any> withPageTransitions(
    provider: (T) -> NavEntry<T>,
    pageContent: @Composable (T, @Composable () -> Unit) -> Unit,
): (T) -> NavEntry<T> = { key ->
    val entry = provider(key)
    NavEntry(key, entry.contentKey, WearPageTransitions + entry.metadata) { pageContent(key) { entry.Content() } }
}

/**
 * The four top-level pages in a horizontal pager; without a full-featured root manager only Home
 * and Settings are shown. Swiping right on the first page leaves the app.
 */
@Composable
private fun WearMainPages(
    home: HomeDashboardState,
    superuser: SuperUserUiState,
    modules: ModuleUiState,
    moduleIcons: Map<String, CatalogModule>,
    settings: SettingsUiState,
    preferences: WearPreferences,
    onHome: (HomeUiAction) -> Unit,
    onSuperUser: (SuperUserUiAction) -> Unit,
    onModule: (ModuleUiAction) -> Unit,
    onSettings: (SettingsUiAction) -> Unit,
    onOpen: (WearRoute) -> Unit,
    onInstall: () -> Unit,
    onTitleChange: (Int) -> Unit,
    hintTarget: MutableFloatState,
    onWebUi: (InstalledModule) -> Unit,
) {
    val activity = LocalActivity.current
    if (!home.isInitialDataLoaded) {
        WearLoadingScreen()
        return
    }
    val pages = if (home.systemStatus.isFullFeatured) listOf(HOME, SUPERUSER, MODULES, SETTINGS) else listOf(HOME, SETTINGS)
    val pagerState = rememberPagerState(pageCount = { pages.size })
    // Keep the shown page when root availability adds or removes pages.
    var previousPages by remember { mutableStateOf(pages) }
    LaunchedEffect(pages) {
        if (pages != previousPages) {
            val selectedPage = previousPages.getOrNull(pagerState.currentPage) ?: HOME
            pagerState.scrollToPage(pages.indexOf(selectedPage).coerceAtLeast(0))
            previousPages = pages
        }
    }
    LaunchedEffect(pagerState.currentPage, home.systemStatus.isFullFeatured) {
        onTitleChange(
            when (pages.getOrNull(pagerState.currentPage)) {
                SUPERUSER -> R.string.superuser
                MODULES -> R.string.module
                SETTINGS -> R.string.settings
                else -> R.string.home
            },
        )
        if (pages.getOrNull(pagerState.currentPage) == HOME) onHome(HomeUiAction.AwaitInitialData)
    }
    // ViewModel gates preserve loaded lists and queries when returning to a page.
    LaunchedEffect(pagerState.currentPage, home.isInitialDataLoaded, home.systemStatus.isFullFeatured) {
        if (!home.isInitialDataLoaded || !home.systemStatus.isFullFeatured) return@LaunchedEffect
        when (pages.getOrNull(pagerState.currentPage)) {
            SUPERUSER -> onSuperUser(SuperUserUiAction.LoadInitialData)
            MODULES -> onModule(ModuleUiAction.LoadInitialData)
        }
    }
    val homeListState = rememberTransformingLazyColumnState()
    val appListState = rememberTransformingLazyColumnState()
    val moduleListState = rememberTransformingLazyColumnState()
    val settingsListState = rememberTransformingLazyColumnState()
    val listStates = remember(homeListState, appListState, moduleListState, settingsListState) {
        listOf(homeListState, appListState, moduleListState, settingsListState)
    }
    val topTolerance = with(LocalDensity.current) { 2.dp.roundToPx() }
    val pagesAtTop by remember(listStates, topTolerance) {
        derivedStateOf {
            listStates.map { it.layoutInfo.totalItemsCount == 0 || it.isAtWearListStart(topTolerance) }
        }
    }
    // Interpolate the title hint between the pages being swiped, so leaving a page with an
    // operations menu fades and lifts it away instead of dropping it in one frame.
    val target = run {
        fun hasPanel(page: Int?): Boolean = when (page) {
            HOME -> home.systemStatus.isRootAvailable
            SUPERUSER, MODULES -> true
            else -> false
        }
        // Use the continuous page position (index + offset). Offsets alone are ambiguous around the
        // -0.5/+0.5 wrap, which made the hint fade out and flicker back mid-swipe.
        val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, pages.lastIndex.toFloat())
        val left = floor(position).toInt().coerceIn(0, pages.lastIndex)
        val right = ceil(position).toInt().coerceIn(0, pages.lastIndex)
        val blend = (position - left).coerceIn(0f, 1f)
        val start = if (hasPanel(pages.getOrNull(left)) && pagesAtTop[pages[left]]) 1f else 0f
        val end = if (hasPanel(pages.getOrNull(right)) && pagesAtTop[pages[right]]) 1f else 0f
        start + (end - start) * blend
    }
    SideEffect { hintTarget.floatValue = target }
    WearSwipeToDismissBox(onDismissed = { activity?.finish() }) { isBackground ->
        if (!isBackground) {
            HorizontalPagerScaffold(
                pagerState = pagerState,
                pageIndicator = {
                    // The indicator belongs to the page; it leaves with it as the panel comes over.
                    val pull = LocalWearPanelPull.current
                    Box(Modifier.graphicsLayer { alpha = 1f - pull.floatValue }) {
                        WearHorizontalPageIndicator(pagerState)
                    }
                },
            ) {
                WearHorizontalPager(
                    modifier = Modifier.fillMaxSize(),
                    state = pagerState,
                    flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(pagerState),
                    key = { pages[it] },
                ) { page ->
                    WearAnimatedPage(pageIndex = page, pagerState = pagerState) {
                        when (pages.getOrNull(page)) {
                            HOME -> WearHomePage(
                                home,
                                { activity?.finish() },
                                { onOpen(WearRoute.Operations(WearOperationsPage.Home)) },
                                homeListState,
                                onInstall = onInstall,
                                onVersionInfo = { onOpen(WearRoute.HomeVersionInfo) },
                                onStatusInfo = { onOpen(WearRoute.HomeStatusInfo) },
                                hasOperationsPanel = true,
                                backToTop = true,
                            )

                            SUPERUSER -> WearSuperUserPage(
                                state = superuser,
                                onRetry = { onSuperUser(SuperUserUiAction.Refresh) },
                                onBack = { activity?.finish() },
                                onOpenPanel = { onOpen(WearRoute.Operations(WearOperationsPage.SuperUser)) },
                                hasOperationsPanel = true,
                                listState = appListState,
                                onAppClick = { uid, packageName -> onOpen(WearRoute.App(uid, packageName)) },
                                backToTop = true,
                            )

                            MODULES -> WearModulesPage(
                                state = modules,
                                moduleIcons = moduleIcons,
                                onOpenPanel = { onOpen(WearRoute.Operations(WearOperationsPage.Modules)) },
                                hasOperationsPanel = true,
                                listState = moduleListState,
                                onModuleClick = { onOpen(WearRoute.Module(it)) },
                                onWebUi = onWebUi,
                                onExecute = { onOpen(WearRoute.ModuleAction(it.dirId)) },
                                onAddShortcut = { module, type -> onOpen(WearRoute.ModuleShortcutAdd(module.id, type)) },
                            )

                            SETTINGS -> WearSettingsPage(
                                settings,
                                home.systemStatus,
                                onSettings,
                                onOpen,
                                { activity?.finish() },
                                preferences = preferences,
                                listState = settingsListState,
                                backToTop = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun WearRoute.BootFlash.toOperation() = FlashOperation.Boot(
    bootUri = bootUri,
    lkm = when {
        lkmUri != null -> LkmSelection.LkmUri(lkmUri)
        kmi != null -> LkmSelection.KmiString(kmi)
        else -> LkmSelection.KmiNone
    },
    ota = ota,
    partition = partition,
    allowShell = allowShell,
    enableAdb = enableAdb,
    forceBackup = forceBackup,
)

/** Only the loaded home state can identify the first-install shortcut. */
internal fun HomeDashboardState.canOpenPatchDirectly(): Boolean = isInitialDataLoaded && systemStatus.ksuVersion == null && systemStatus.kernelVersion.isGKI()
