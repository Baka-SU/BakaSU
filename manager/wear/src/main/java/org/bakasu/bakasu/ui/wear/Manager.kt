package org.bakasu.bakasu.ui.wear

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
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
import androidx.wear.compose.material3.MaterialTheme
import kotlin.math.ceil
import kotlinx.coroutines.channels.ReceiveChannel
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.FlashOperation
import org.bakasu.bakasu.domain.model.HomeDashboardState
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.LkmSelection
import org.bakasu.bakasu.ui.util.ActivityResumeEffect
import org.bakasu.bakasu.ui.util.rememberTemplateImport
import org.bakasu.bakasu.ui.viewmodel.HomeUiAction
import org.bakasu.bakasu.ui.viewmodel.HomeUiEvent
import org.bakasu.bakasu.ui.viewmodel.HomeViewModel
import org.bakasu.bakasu.ui.viewmodel.LinkViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiEvent
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.bakasu.bakasu.ui.viewmodel.TemplateViewModel
import org.bakasu.bakasu.ui.wear.component.Background
import org.bakasu.bakasu.ui.wear.component.ErrorDialog
import org.bakasu.bakasu.ui.wear.component.LinkHost
import org.bakasu.bakasu.ui.wear.component.LoadingScreen
import org.bakasu.bakasu.ui.wear.component.OperationsBackHandler
import org.bakasu.bakasu.ui.wear.component.OperationsHintOverlay
import org.bakasu.bakasu.ui.wear.component.OperationsHintRegistry
import org.bakasu.bakasu.ui.wear.component.OperationsHost
import org.bakasu.bakasu.ui.wear.component.SwipeToDismissBox
import org.bakasu.bakasu.ui.wear.component.TimeText
import org.bakasu.bakasu.ui.wear.component.TimeTitleLayout
import org.bakasu.bakasu.ui.wear.component.WearHorizontalPager
import org.bakasu.bakasu.ui.wear.component.isAtListStart
import org.bakasu.bakasu.ui.wear.component.rememberOperationsSceneStrategy
import org.bakasu.bakasu.ui.wear.screen.flash.Ak3InstallPage
import org.bakasu.bakasu.ui.wear.screen.flash.FlashPage
import org.bakasu.bakasu.ui.wear.screen.flash.InstallPage
import org.bakasu.bakasu.ui.wear.screen.flash.KernelFlashPage
import org.bakasu.bakasu.ui.wear.screen.flash.LkmInstallPage
import org.bakasu.bakasu.ui.wear.screen.logs.BugreportPage
import org.bakasu.bakasu.ui.wear.screen.logs.LogEffects
import org.bakasu.bakasu.ui.wear.screen.logs.logEntries
import org.bakasu.bakasu.ui.wear.screen.main.HomePage
import org.bakasu.bakasu.ui.wear.screen.main.HomeStatusInfoPage
import org.bakasu.bakasu.ui.wear.screen.main.HomeVersionInfoPage
import org.bakasu.bakasu.ui.wear.screen.main.ModuleEvents
import org.bakasu.bakasu.ui.wear.screen.main.ModulesPage
import org.bakasu.bakasu.ui.wear.screen.main.SettingsPage
import org.bakasu.bakasu.ui.wear.screen.main.SuperUserPage
import org.bakasu.bakasu.ui.wear.screen.module.ModuleInstallConfirmDialog
import org.bakasu.bakasu.ui.wear.screen.module.SelectionPage
import org.bakasu.bakasu.ui.wear.screen.module.TemplateEditor
import org.bakasu.bakasu.ui.wear.screen.module.appEntries
import org.bakasu.bakasu.ui.wear.screen.module.moduleEntries
import org.bakasu.bakasu.ui.wear.screen.module.rememberModuleInstaller
import org.bakasu.bakasu.ui.wear.screen.module.rememberRepositoryPageLoading
import org.bakasu.bakasu.ui.wear.screen.module.rememberTemplateLoading
import org.bakasu.bakasu.ui.wear.screen.module.repositoryEntries
import org.bakasu.bakasu.ui.wear.screen.module.templateEntries
import org.bakasu.bakasu.ui.wear.screen.settings.AboutDetail
import org.bakasu.bakasu.ui.wear.screen.settings.AdvancedSettingsEffects
import org.bakasu.bakasu.ui.wear.screen.settings.ColorPage
import org.bakasu.bakasu.ui.wear.screen.settings.CustomColorPage
import org.bakasu.bakasu.ui.wear.screen.settings.DpiPage
import org.bakasu.bakasu.ui.wear.screen.settings.GitHubLoginPage
import org.bakasu.bakasu.ui.wear.screen.settings.LicenseDetailPage
import org.bakasu.bakasu.ui.wear.screen.settings.LicensePage
import org.bakasu.bakasu.ui.wear.screen.settings.ProxyPage
import org.bakasu.bakasu.ui.wear.screen.settings.UninstallPage
import org.bakasu.bakasu.ui.wear.screen.settings.advancedSettingsEntries
import org.bakasu.bakasu.ui.wear.screen.settings.toColorHsv
import org.bakasu.bakasu.ui.wear.screen.susfs.SuSFSPage
import org.bakasu.bakasu.ui.wear.screen.webui.BrowserPage
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import org.koin.compose.viewmodel.koinViewModel

private enum class MainDestination(
    @StringRes val title: Int,
    val operations: OperationsPage? = null,
    val rootRequired: Boolean = false,
) {
    Home(R.string.home, OperationsPage.Home),
    SuperUser(R.string.superuser, OperationsPage.SuperUser, rootRequired = true),
    Modules(R.string.module, OperationsPage.Modules, rootRequired = true),
    Settings(R.string.settings),
}

@Composable
fun ManagerScreen(intentChannel: ReceiveChannel<Intent>) {
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val context = LocalContext.current
    val homeViewModel = koinViewModel<HomeViewModel>()
    val settingsViewModel = koinViewModel<SettingsViewModel>()
    val linkViewModel = koinViewModel<LinkViewModel>()
    var mainDestination by rememberSaveable { mutableStateOf(MainDestination.Home) }
    val home by homeViewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()

    var settingsError by remember { mutableStateOf<String?>(null) }
    var logError by remember { mutableStateOf<String?>(null) }
    var colorDraft by rememberSaveable { mutableStateOf<FloatArray?>(null) }
    val operationFailedText = stringResource(R.string.operation_failed)

    val navigator = rememberNavigator(
        onChange = {
            settingsError = null
            linkViewModel.onNavigation()
        },
        onExit = { activity?.finish() },
    )
    fun open(route: Route) {
        if (route == Route.CustomColor && navigator.top != route) colorDraft = null
        navigator.open(route)
    }
    var templateBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var browserBack by remember { mutableStateOf<Pair<Route.Browser, () -> Unit>?>(null) }
    fun back() {
        if (navigator.top is Route.Browser && browserBack?.first == navigator.top) {
            browserBack?.second?.invoke()
            return
        }
        if (navigator.top is Route.TemplateEditor && templateBack != null) templateBack?.invoke() else navigator.back()
    }

    val repositoryPageLoading = if (Route.ModuleRepo in navigator.backStack) rememberRepositoryPageLoading() else false
    val templateRoute = navigator.backStack.firstOrNull {
        it == Route.Templates || it is Route.AppProfileTemplateChoice || it is Route.AppProfileCustom
    } as Route?
    val templateLoading = rememberTemplateLoading(templateRoute)
    val importTemplates: () -> Unit = if (Route.Templates in navigator.backStack) {
        rememberTemplateImport(koinActivityViewModel<TemplateViewModel>()) {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
        }
    } else {
        {}
    }
    val operationsOnTop = navigator.top is Route.Operations

    val installer = rememberModuleInstaller(navigator) {
        Toast.makeText(context, operationFailedText, Toast.LENGTH_SHORT).show()
    }
    val dispatchSettings: (SettingsUiAction) -> Unit = {
        settingsError = null
        settingsViewModel.dispatch(it)
    }

    LaunchedEffect(home.isInitialDataLoaded, home.systemStatus.isFullFeatured, home.systemInfo.susfsEnabled, home.systemStatus.isRootAvailable) {
        navigator.closeUnavailable(home)
    }
    if (Route.Logs in navigator.backStack) {
        LogEffects(navigator, onError = { logError = it }) {
            settingsViewModel.dispatch(SettingsUiAction.LoadFeatureSettings)
        }
    }
    AdvancedSettingsEffects(navigator) { homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false)) }
    var observeModuleEvents by remember { mutableStateOf(false) }
    if (observeModuleEvents || mainDestination == MainDestination.Modules ||
        navigator.backStack.any { it is Route.Module || it is Route.ModuleInstall || it is Route.ModuleAction }
    ) {
        SideEffect { observeModuleEvents = true }
        ModuleEvents()
    }
    LaunchedEffect(homeViewModel, context) {
        homeViewModel.events.collect { event ->
            if (event is HomeUiEvent.Error && event.message.isNotBlank()) {
                Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(settingsViewModel, resources) {
        settingsViewModel.events.collect { event ->
            when (event) {
                is SettingsUiEvent.Error -> settingsError = event.message

                is SettingsUiEvent.Message -> {
                    settingsError = null
                    val message = event.formatArg?.let { resources.getString(event.stringResource, it) }
                        ?: resources.getString(event.stringResource)
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    if (event.stringResource == R.string.wear_theme_color_applied && (navigator.top == Route.CustomColor || navigator.top == Route.Color)) {
                        back()
                    }
                }

                SettingsUiEvent.RestartActivity -> activity?.recreate()
            }
        }
    }

    ErrorDialog(settingsError?.ifBlank { operationFailedText }) { settingsError = null }
    ModuleInstallConfirmDialog(installer) {
        Toast.makeText(context, operationFailedText, Toast.LENGTH_SHORT).show()
    }
    if (home.isInitialDataLoaded) {
        IntentDispatcher(intentChannel, navigator, installer)
    }
    val viewModelStores = rememberViewModelStoreProvider()
    val mainPanelPull = remember { mutableFloatStateOf(0f) }
    val mainHintTarget = remember { mutableFloatStateOf(0f) }
    val mainRoute = navigator.top ?: Route.Main
    val hintRegistry = remember { OperationsHintRegistry() }
    val activeHint = hintRegistry[navigator.contentTop]
    val rootScreenActive = androidx.wear.compose.foundation.LocalScreenIsActive.current
    val hintTarget = when {
        !rootScreenActive || mainRoute is Route.Operations -> 0f
        mainRoute == Route.Main -> mainHintTarget.floatValue
        activeHint?.state?.visible == true && home.systemStatus.isFullFeatured -> 1f
        else -> 0f
    }
    val mainHintAmount = animateFloatAsState(
        targetValue = hintTarget,
        animationSpec = tween(240, easing = LinearEasing),
    )
    val mainTitleText = stringResource(if (mainRoute == Route.Main) mainDestination.title else mainRoute.titleResource)
    TimeTitleLayout(navigator.top to mainDestination) {
        AppScaffold(
            timeText = {
                Box(Modifier.offset { IntOffset(0, (7.dp * mainHintAmount.value).roundToPx()) }) { TimeText(mainTitleText) }
            },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(Modifier.fillMaxSize()) {
                val scheme = MaterialTheme.colorScheme
                val pageScheme = remember(scheme) { scheme.copy(background = Color.Black) }
                MaterialTheme(colorScheme = pageScheme) {
                    NavDisplay(
                        modifier = Modifier.fillMaxSize(),
                        backStack = navigator.backStack.filterNot { it is Route.Operations },
                        onBack = { back() },
                        sceneStrategies = listOf(rememberOperationsSceneStrategy(isUserSwipeEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA || settings.enableSwipeDismiss && navigator.top !is Route.Browser && !operationsOnTop)),
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(viewModelStores),
                            remember { NavEntryDecorator<NavKey> { entry -> Background { entry.Content() } } },
                            navigator.searchCleanup,
                        ),
                        entryProvider = withPageTransitions(
                            entryProvider {
                                entry<Route.Main> {
                                    MainPages(
                                        home = home,
                                        settings = settings,
                                        onHome = homeViewModel::dispatch,
                                        onSettings = dispatchSettings,
                                        onOpen = ::open,
                                        onInstall = {
                                            open(if (home.isInitialDataLoaded && home.systemStatus.ksuVersion == null && home.systemStatus.kernelVersion.isGKI()) Route.LkmInstall else Route.KernelInstall)
                                        },
                                        selectedDestination = mainDestination,
                                        onDestinationChange = { mainDestination = it },
                                        hintTarget = mainHintTarget,
                                        onWebUi = { linkViewModel.openWebUi(it.dirId, it.name) },
                                    )
                                }
                                moduleEntries(navigator, installer, onWebUi = { linkViewModel.openWebUi(it.dirId, it.name) }, onOpenLink = linkViewModel::open) {
                                    homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
                                }
                                repositoryEntries(navigator, installer, repositoryPageLoading, linkViewModel::open)
                                appEntries(navigator, templateLoading)
                                entry<Route.HomeVersionInfo> { HomeVersionInfoPage(home, ::back) }
                                entry<Route.HomeStatusInfo> { HomeStatusInfoPage(home, ::back) }
                                logEntries(navigator, logError) { logError = null }
                                entry<Route.Settings> { route ->
                                    ActivityResumeEffect(settingsViewModel) {
                                        settingsViewModel.dispatch(SettingsUiAction.LoadFeatureSettings)
                                    }
                                    SettingsPage(
                                        settings,
                                        home.systemStatus,
                                        dispatchSettings,
                                        ::open,
                                        ::back,
                                        route.category,
                                    )
                                }
                                entry<Route.Selection> { route ->
                                    SelectionPage(
                                        route.selection,
                                        settings,
                                        ::back,
                                        dispatchSettings,
                                    )
                                }
                                entry<Route.CustomColor> {
                                    val seed = themeSeedColor(koinInject())
                                    CustomColorPage(
                                        colorDraft ?: remember(seed) { seed.toColorHsv() },
                                        settings,
                                        onHsvChange = { colorDraft = it },
                                        onAction = dispatchSettings,
                                        onBack = ::back,
                                    )
                                }
                                entry<Route.Color> {
                                    ColorPage(settings, ::back, dispatchSettings, ::open)
                                }
                                entry<Route.Proxy> {
                                    ProxyPage(settings.proxy, ::back) {
                                        dispatchSettings(SettingsUiAction.SetProxy(it))
                                    }
                                }
                                entry<Route.GitHubLogin> {
                                    GitHubLoginPage(::back, linkViewModel::open)
                                }
                                entry<Route.Dpi> {
                                    DpiPage(settings, ::back, dispatchSettings, ::open)
                                }
                                templateEntries(navigator, templateLoading)
                                entry<Route.TemplateEditor> { route ->
                                    TemplateEditor(route.id, route.readOnly, route.creation, { templateBack = it }, { navigator.back() })
                                }
                                entry<Route.SuSFS> {
                                    SuSFSPage(::back)
                                }
                                advancedSettingsEntries(navigator, DynamicManagerTransitions)
                                entry<Route.Uninstall> {
                                    UninstallPage(::back) { restore -> open(Route.UninstallFlash(restore)) }
                                }
                                entry<Route.UninstallFlash> { route ->
                                    FlashPage(if (route.restore) FlashOperation.Restore else FlashOperation.Uninstall, ::back) {
                                        homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
                                    }
                                }
                                entry<Route.KernelInstall> {
                                    InstallPage(::back, ::open) {
                                        if (navigator.top == Route.KernelInstall) navigator.replace(Route.LkmInstall)
                                    }
                                }
                                entry<Route.LkmInstall> {
                                    LkmInstallPage(::back, ::open)
                                }
                                entry<Route.Ak3Install> { route ->
                                    Ak3InstallPage(::back, ::open, route.uri)
                                }
                                entry<Route.BootFlash> { route ->
                                    FlashPage(route.toOperation(), ::back) {
                                        homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
                                    }
                                }
                                entry<Route.KernelFlash> { route ->
                                    KernelFlashPage(route.uri, route.slot, route.skipKsud, ::back)
                                }
                                entry<Route.Reboot> {
                                    RebootPanel(home.systemStatus.isRootAvailable, ::back) {
                                        homeViewModel.dispatch(HomeUiAction.Reboot(it))
                                    }
                                }
                                entry<Route.Bugreport> {
                                    BugreportPage(::back)
                                }
                                entry<Route.About> {
                                    AboutDetail(
                                        onBack = ::back,
                                        onOpenLink = linkViewModel::open,
                                        onLicenses = { open(Route.Licenses) },
                                    )
                                }
                                entry<Route.Licenses> {
                                    LicensePage(::back) { open(Route.LicenseDetail(it)) }
                                }
                                entry<Route.LicenseDetail> { route ->
                                    LicenseDetailPage(route.index, ::back, linkViewModel::open)
                                }
                                entry<Route.Browser> { route ->
                                    BrowserPage(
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
                                val route = key as Route
                                val pageOperations = when (route) {
                                    Route.Main -> mainDestination.operations
                                    Route.Logs -> OperationsPage.Logs
                                    Route.Umount -> OperationsPage.Umount
                                    Route.ModuleRepo -> OperationsPage.Repository
                                    Route.DynamicManagerApps, Route.DynamicManagerSearchResults -> OperationsPage.DynamicManagerApps
                                    Route.Templates -> OperationsPage.Templates
                                    is Route.AppProfileTemplateChoice -> OperationsPage.TemplateChoice
                                    else -> null
                                }
                                val menu = pageOperations?.let { navigator.operationsFor(route) }
                                val operationsPage = menu?.page ?: pageOperations
                                val closeMenu: () -> Unit = { if (menu != null && navigator.top == menu) back() }
                                OperationsHost(
                                    menuKey = operationsPage,
                                    menuOpen = menu != null,
                                    menuActive = menu != null && navigator.top == menu,
                                    pullState = mainPanelPull.takeIf { route == Route.Main },
                                    hintRegistry = hintRegistry.takeUnless { route == Route.Main },
                                    hintKey = route,
                                    hintActive = route == navigator.contentTop && home.systemStatus.isFullFeatured,
                                    menuContent = { onClosing ->
                                        if (operationsPage != null) {
                                            OperationsPanel(
                                                page = operationsPage,
                                                onBack = closeMenu,
                                                onOpen = ::open,
                                                onImportTemplates = importTemplates,
                                                onClearLogError = { logError = null },
                                                onRefresh = if (operationsPage == OperationsPage.TemplateChoice) templateLoading::refresh else null,
                                                isRefreshing = when (operationsPage) {
                                                    OperationsPage.TemplateChoice -> templateLoading.loading || templateLoading.refreshing
                                                    OperationsPage.Repository -> repositoryPageLoading
                                                    else -> false
                                                },
                                                onSearch = {
                                                    when (operationsPage) {
                                                        OperationsPage.SuperUser -> open(Route.AppSearch)

                                                        OperationsPage.Modules -> open(Route.ModuleSearch)

                                                        OperationsPage.Logs -> open(Route.LogSearch)

                                                        OperationsPage.TemplateChoice -> {
                                                            if (route is Route.AppProfileTemplateChoice) {
                                                                open(Route.AppProfileTemplateSearch(route.uid, route.packageName))
                                                            }
                                                        }

                                                        OperationsPage.Templates -> open(Route.TemplateSearch)

                                                        OperationsPage.DynamicManagerApps -> open(Route.DynamicManagerSearch)

                                                        OperationsPage.Repository -> open(Route.ModuleRepoSearch)

                                                        OperationsPage.Umount -> open(Route.UmountSearch)

                                                        else -> Unit
                                                    }
                                                },
                                                onInstall = installer::pickFile,
                                                rootAvailable = home.systemStatus.isRootAvailable,
                                                fullFeatured = home.systemStatus.isFullFeatured,
                                                susfsAvailable = home.systemInfo.susfsEnabled,
                                                onReboot = { homeViewModel.dispatch(HomeUiAction.Reboot(it)) },
                                                onClosing = onClosing,
                                            )
                                        }
                                    },
                                    content = content,
                                )
                            },
                        ),
                    )
                }
                OperationsBackHandler(operationsOnTop, blockRightSwipe = true) { back() }
                OperationsHintOverlay(
                    { mainHintAmount.value },
                    { if (navigator.contentTop == Route.Main) mainPanelPull.floatValue else activeHint?.pull?.floatValue ?: 0f },
                    activeHint?.state?.title ?: mainTitleText,
                )
                LinkHost(linkViewModel) { url ->
                    linkViewModel.navigateWithinLink { open(Route.Browser(url)) }
                }
            }
        }
    }
}

private val PageTransitions: Map<String, Any> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
    val popTransition = (
        scaleIn(initialScale = 0.9f, animationSpec = tween(easing = LinearEasing)) +
            slideInHorizontally(initialOffsetX = { -it / 4 }, animationSpec = tween(easing = LinearEasing)) +
            fadeIn(initialAlpha = 0.5f, animationSpec = tween(easing = LinearEasing))
        ) togetherWith
        (
            slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(easing = LinearEasing)) +
                scaleOut(targetScale = 0.9f, animationSpec = tween(easing = LinearEasing))
            )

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

private val DynamicManagerTransitions: Map<String, Any> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
    NavDisplay.transitionSpec {
        (
            slideInHorizontally(initialOffsetX = { it / 4 }, animationSpec = tween(180)) +
                fadeIn(animationSpec = tween(180))
            ) togetherWith ExitTransition.None
    }
} else {
    emptyMap()
}

fun <T : Any> withPageTransitions(
    provider: (T) -> NavEntry<T>,
    pageContent: @Composable (T, @Composable () -> Unit) -> Unit,
): (T) -> NavEntry<T> = { key ->
    val entry = provider(key)
    NavEntry(key, entry.contentKey, PageTransitions + entry.metadata) { pageContent(key) { entry.Content() } }
}

@Composable
private fun MainPages(
    home: HomeDashboardState,
    settings: SettingsUiState,
    onHome: (HomeUiAction) -> Unit,
    onSettings: (SettingsUiAction) -> Unit,
    onOpen: (Route) -> Unit,
    onInstall: () -> Unit,
    selectedDestination: MainDestination,
    onDestinationChange: (MainDestination) -> Unit,
    hintTarget: MutableFloatState,
    onWebUi: (InstalledModule) -> Unit,
) {
    val activity = LocalActivity.current
    if (!home.isInitialDataLoaded) {
        LoadingScreen()
        return
    }
    val fullFeatured = home.systemStatus.isFullFeatured
    val pages = remember(fullFeatured) {
        MainDestination.entries.filter { fullFeatured || !it.rootRequired }
    }
    val listStates = MainDestination.entries.associateWith { destination ->
        key(destination.name) { rememberTransformingLazyColumnState() }
    }
    val pagerState = key(fullFeatured) {
        rememberPagerState(initialPage = pages.indexOf(selectedDestination).coerceAtLeast(0), pageCount = { pages.size })
    }
    val current = pages[pagerState.currentPage]
    LaunchedEffect(pagerState, current) {
        onDestinationChange(current)
        if (current == MainDestination.Home) onHome(HomeUiAction.AwaitInitialData)
    }

    val rootAvailable = home.systemStatus.isRootAvailable
    val topTolerance = with(LocalDensity.current) { 2.dp.roundToPx() }
    LaunchedEffect(pagerState, listStates, rootAvailable, topTolerance, hintTarget) {
        fun hintAt(index: Int): Float {
            val destination = pages[index]
            if (destination.operations == null || (destination == MainDestination.Home && !rootAvailable)) return 0f
            val state = listStates.getValue(destination)
            return if (state.layoutInfo.totalItemsCount == 0 || state.isAtListStart(topTolerance)) 1f else 0f
        }

        snapshotFlow {
            val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, pages.lastIndex.toFloat())
            val left = position.toInt()
            lerp(hintAt(left), hintAt(ceil(position).toInt()), position - left)
        }.collect { hintTarget.floatValue = it }
    }

    SwipeToDismissBox(onDismissed = { activity?.finish() }) { isBackground ->
        if (isBackground) return@SwipeToDismissBox
        WearHorizontalPager(pagerState, pages) { destination ->
            val listState = listStates.getValue(destination)
            val openPanel: () -> Unit = { destination.operations?.let { onOpen(Route.Operations(it)) } }
            when (destination) {
                MainDestination.Home -> HomePage(
                    home,
                    { activity?.finish() },
                    openPanel,
                    listState,
                    onInstall = onInstall,
                    onReboot = { onHome(HomeUiAction.Reboot(it)) },
                    hasOperationsPanel = true,
                    backToTop = true,
                )

                MainDestination.SuperUser -> SuperUserPage(
                    onBack = { activity?.finish() },
                    onOpenPanel = openPanel,
                    hasOperationsPanel = true,
                    listState = listState,
                    onAppClick = { uid, packageName -> onOpen(Route.App(uid, packageName)) },
                    backToTop = true,
                )

                MainDestination.Modules -> ModulesPage(
                    onOpenPanel = openPanel,
                    hasOperationsPanel = true,
                    listState = listState,
                    onModuleClick = { onOpen(Route.Module(it)) },
                    onWebUi = onWebUi,
                    onExecute = { onOpen(Route.ModuleAction(it.dirId)) },
                    onAddShortcut = { module, type -> onOpen(Route.ModuleShortcutAdd(module.id, type)) },
                )

                MainDestination.Settings -> SettingsPage(
                    settings,
                    home.systemStatus,
                    onSettings,
                    onOpen,
                    { activity?.finish() },
                    listState = listState,
                    backToTop = true,
                )
            }
        }
    }
}

private fun Route.BootFlash.toOperation() = FlashOperation.Boot(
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
