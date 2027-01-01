package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.material3.ButtonDefaults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.ActionsSourceMode
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.FlashOperation
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleActions
import org.bakasu.bakasu.domain.model.ModuleUpdateMetadata
import org.bakasu.bakasu.domain.model.ModuleUpdateVerification
import org.bakasu.bakasu.domain.usecase.FindModuleUpdateSourceUseCase
import org.bakasu.bakasu.ui.viewmodel.ExecuteModuleActionUiAction
import org.bakasu.bakasu.ui.viewmodel.ExecuteModuleActionUiEvent
import org.bakasu.bakasu.ui.viewmodel.ExecuteModuleActionViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleChangelogViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.wear.ModulePanel
import org.bakasu.bakasu.ui.wear.Navigator
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.Chip
import org.bakasu.bakasu.ui.wear.component.DocumentPage
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.LogPage
import org.bakasu.bakasu.ui.wear.component.ModuleHeader
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SearchPage
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.toLogLines
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.ui.wear.rememberSearchSubmission
import org.bakasu.bakasu.ui.wear.screen.flash.FlashPage
import org.bakasu.bakasu.ui.wear.screen.main.installedModuleIcons
import org.bakasu.bakasu.ui.wear.screen.main.installedModulesViewModel
import org.bakasu.bakasu.ui.wear.screen.search.ModuleSearchResults
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ModuleUpdatePage(
    module: InstalledModule?,
    onBack: () -> Unit,
    onDownload: (InstalledModule, ModuleUpdateMetadata, ModuleUpdateVerification, CatalogModule?) -> Unit,
    onChangelog: () -> Unit,
    resolveUpdate: suspend (InstalledModule) -> ModuleUpdateVerification,
    canInstallUpdate: (InstalledModule, ModuleUpdateVerification) -> Boolean,
    removalPending: Boolean,
) {
    val scope = rememberCoroutineScope()
    val active by rememberUpdatedState(LocalScreenIsActive.current)
    val currentModule by rememberUpdatedState(module)
    val currentDownload by rememberUpdatedState(onDownload)
    var resolving by remember(module) { mutableStateOf(false) }
    var verificationFailed by remember(module) { mutableStateOf(false) }
    val verificationError = stringResource(R.string.repo_update_unverifiable)
    FeedbackEffect(if (verificationFailed) verificationError else null) { verificationFailed = false }
    var artwork by remember(module) { mutableStateOf<CatalogModule?>(null) }
    val update = module?.moduleUpdate
    if (module != null && update != null) {
        val findSource = koinInject<FindModuleUpdateSourceUseCase>()
        LaunchedEffect(module) {
            artwork = findSource(module.id, module.updateJson, update.zipUrl)
        }
    }
    ScreenList(onBack = onBack, isRefreshing = resolving) { spec ->
        item { PageHeader(spec, stringResource(R.string.module_update)) }
        if (module != null && update != null) {
            item {
                ModuleHeader(spec, module, artwork, stringResource(AppR.string.wear_update_version, module.version.ifBlank { stringResource(R.string.unknown) }, update.version))
            }
            item {
                ActionButton(
                    spec,
                    Icons.AutoMirrored.Rounded.Article,
                    stringResource(R.string.module_changelog),
                    onChangelog,
                    enabled = update.changelog.isNotBlank(),
                    secondaryText = stringResource(if (update.changelog.isBlank()) AppR.string.wear_update_changelog_unavailable else AppR.string.wear_update_changelog_summary),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                )
            }
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.Download,
                    stringResource(AppR.string.wear_update_download),
                    {
                        resolving = true
                        scope.launch {
                            try {
                                val verification = resolveUpdate(module)
                                if (active && currentModule == module) {
                                    if (!canInstallUpdate(module, verification)) {
                                        verificationFailed = true
                                    } else {
                                        currentDownload(module, update, verification, artwork)
                                    }
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                if (active && currentModule == module) verificationFailed = true
                            } finally {
                                resolving = false
                            }
                        }
                    },
                    enabled = !resolving && ModuleActions(module, removalPending).canUpdate,
                    secondaryText = stringResource(AppR.string.wear_update_to, update.version),
                )
            }
        }
    }
}

@Composable
fun ModuleChangelogPage(module: InstalledModule?, onBack: () -> Unit) {
    val url = module?.moduleUpdate?.changelog.orEmpty()
    val source = module?.updateJson.orEmpty()
    val viewModel = koinViewModel<ModuleChangelogViewModel>(key = "$source#$url", parameters = { parametersOf(url, source) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    DocumentPage(
        title = stringResource(R.string.module_changelog),
        document = state.document,
        loading = state.loading,
        error = state.error?.let { stringResource(R.string.module_changelog_failed, it) },
        emptyText = stringResource(AppR.string.wear_update_changelog_unavailable),
        onRetry = viewModel::load,
        onBack = onBack,
    )
}

@Composable
fun ExecuteModulePage(moduleId: String, onBack: () -> Unit, onCompleted: () -> Unit) {
    val viewModel = koinViewModel<ExecuteModuleActionViewModel>(parameters = { parametersOf(moduleId) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    var successful by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.OperationStatus)
    var result by remember { mutableStateOf<String?>(null) }
    val saved = stringResource(R.string.log_saved)
    val failed = stringResource(R.string.operation_failed)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ExecuteModuleActionUiEvent.Completed -> {
                    successful = event.successful
                    onCompleted()
                }

                is ExecuteModuleActionUiEvent.LogSaved -> result = saved

                is ExecuteModuleActionUiEvent.Error -> result = failed
            }
        }
    }
    val lines = remember(state.output) { state.output.toLogLines() }
    val fullLog = stringResource(AppR.string.wear_full_log)

    SubNavigation(navigator) { route ->
        if (route == Route.OperationLog) {
            LogPage(fullLog, lines, following = state.running) { navigator.back() }
            return@SubNavigation
        }

        ScreenList(onBack = onBack) { spec ->
            item { PageHeader(spec, stringResource(AppR.string.wear_execute_action)) }
            item { SectionHeader(spec, stringResource(AppR.string.wear_execution_status)) }
            item {
                Chip(
                    spec,
                    stringResource(
                        when (successful) {
                            true -> R.string.module_action_success
                            false -> R.string.operation_failed
                            null -> AppR.string.wear_running
                        },
                    ),
                    secondaryLabel = lines.lastOrNull { it.isNotBlank() },
                    icon = when (successful) {
                        true -> Icons.Rounded.CheckCircle
                        false -> Icons.Rounded.Error
                        null -> Icons.Rounded.PlayArrow
                    },
                )
            }
            item {
                ActionButton(
                    spec,
                    Icons.AutoMirrored.Rounded.Article,
                    fullLog,
                    { navigator.open(Route.OperationLog) },
                    secondaryText = stringResource(AppR.string.wear_install_log_summary),
                )
            }
            item { SectionHeader(spec, stringResource(AppR.string.wear_operations)) }
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.Save,
                    stringResource(AppR.string.wear_save_output),
                    { viewModel.dispatch(ExecuteModuleActionUiAction.SaveLog) },
                    enabled = !state.running,
                    secondaryText = stringResource(AppR.string.wear_save_output_summary),
                )
            }
        }
        FeedbackEffect(result) { result = null }
    }
}

internal fun EntryProviderScope<NavKey>.moduleEntries(
    navigator: Navigator,
    installer: ModuleInstaller,
    onWebUi: (InstalledModule) -> Unit,
    onOpenLink: (String) -> Unit,
    onInstalled: () -> Unit,
) {
    entry<Route.Module> { route ->
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        val module = modules.moduleList.firstOrNull { it.id == route.id }
        val source by produceState<ActionsSource?>(null, moduleViewModel, module, navigator.top == route) { value = moduleViewModel.actionsSource(route.id).getOrNull() }
        val canSelectBuild = module != null && !module.remove && !module.update && module.dirId !in modules.pendingRemovals && source?.mode == ActionsSourceMode.Actions.value
        ModuleDetail(
            module = module,
            artwork = installedModuleIcons()[route.id],
            onBack = navigator::back,
            onEnabledChange = { id, enabled -> moduleViewModel.dispatch(ModuleUiAction.SetEnabled(id, enabled)) },
            onRemove = { id, removed -> moduleViewModel.dispatch(ModuleUiAction.SetRemoved(id, removed)) },
            onWebUi = onWebUi,
            onExecute = { navigator.open(Route.ModuleAction(it.dirId)) },
            onAddShortcut = { module, type -> navigator.open(Route.ModuleShortcutAdd(module.id, type)) },
            onUpdate = { navigator.open(Route.ModuleUpdate(it.id)) },
            onUpdateSource = { navigator.open(Route.ActionsSource(route.id)) },
            onSelectBuild = if (canSelectBuild) ({ navigator.open(Route.ActionsBuilds(route.id)) }) else null,
            removalPending = module?.dirId in modules.pendingRemovals,
        )
    }
    entry<Route.ModuleShortcutAdd> { route ->
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        val module = modules.moduleList.firstOrNull { it.id == route.id }
        if (module != null) {
            ModuleShortcutAddPage(module, route, navigator::back)
        } else {
            ScreenList(isLoading = modules.isRefreshing, onBack = navigator::back) { spec ->
                item { EmptyState(spec, Icons.Rounded.Extension, stringResource(R.string.repo_module_unavailable)) }
            }
        }
    }
    entry<Route.ModuleAction> { route ->
        val moduleViewModel = koinActivityViewModel<ModuleViewModel>()
        ExecuteModulePage(route.id, navigator::back) { moduleViewModel.dispatch(ModuleUiAction.Refresh()) }
    }
    entry<Route.ModuleUpdate> { route ->
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        val module = modules.moduleList.firstOrNull { it.id == route.id }
        val artifact = module?.moduleUpdate?.actionsArtifact
        if (artifact != null) {
            ActionsUpdatePage(
                module,
                artifact,
                moduleViewModel::actionsBuildConflict,
                navigator::back,
                onInstall = { navigator.replace(Route.ModuleInstall(it)) },
                onOpenLink = onOpenLink,
                onSelectBuild = { navigator.replace(Route.ActionsBuilds(route.id)) },
            )
            return@entry
        }
        ModuleUpdatePage(
            module,
            navigator::back,
            installer::update,
            onChangelog = { navigator.open(Route.ModuleChangelog(route.id)) },
            resolveUpdate = moduleViewModel::resolveUpdate,
            canInstallUpdate = moduleViewModel::canInstallUpdate,
            removalPending = module?.dirId in modules.pendingRemovals,
        )
    }
    entry<Route.ActionsSource> { route ->
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        val module = modules.moduleList.firstOrNull { it.id == route.id }
        ActionsSourcePage(route.id, module?.updateJson.orEmpty(), navigator::back, onLogin = { navigator.open(Route.GitHubLogin) }) {
            moduleViewModel.dispatch(ModuleUiAction.Refresh(manual = true))
            navigator.back()
        }
    }
    entry<Route.ActionsBuilds> { route ->
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        val module = modules.moduleList.firstOrNull { it.id == route.id }
        val source by produceState<ActionsSource?>(null, moduleViewModel) {
            value = moduleViewModel.actionsSource(route.id).getOrNull()
            if (value == null) navigator.back()
        }
        if (module == null) {
            ScreenList(isLoading = modules.isRefreshing, onBack = navigator::back) { spec ->
                item { EmptyState(spec, Icons.Rounded.Extension, stringResource(R.string.actions_module_missing)) }
            }
            return@entry
        }
        ActionsBuildsPage(
            module,
            source,
            moduleViewModel::actionsBuildConflict,
            navigator::back,
            onInstall = { navigator.replace(Route.ModuleInstall(it)) },
            onOpenLink = onOpenLink,
        )
    }
    entry<Route.ModuleChangelog> { route ->
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        ModuleChangelogPage(modules.moduleList.firstOrNull { it.id == route.id }, navigator::back)
    }
    entry<Route.ModuleInstall> { route ->
        val moduleViewModel = koinActivityViewModel<ModuleViewModel>()
        FlashPage(FlashOperation.Module(route.uri), navigator::back) {
            moduleViewModel.dispatch(ModuleUiAction.MarkNeedRefresh)
            moduleViewModel.dispatch(ModuleUiAction.Refresh())
            onInstalled()
        }
    }
    entry<Route.ModuleSort> {
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        ModulePanel(modules, navigator::back, moduleViewModel::dispatch)
    }
    entry<Route.ModuleSearch> {
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        key(navigator.searchInputVisit) {
            val submission = rememberSearchSubmission(navigator, Route.ModuleSearch)
            SearchPage(stringResource(R.string.search_modules), "installed-modules", modules.search, navigator::back, onAdvanced = { navigator.open(Route.ModuleSort) }) {
                submission.submit(Route.ModuleSearchResults, it) { query ->
                    moduleViewModel.dispatch(ModuleUiAction.Search(query))
                }
            }
        }
    }
    entry<Route.ModuleSearchResults>(clazzContentKey = { it.toString() }) {
        val moduleViewModel = installedModulesViewModel()
        val modules by moduleViewModel.uiState.collectAsStateWithLifecycle()
        navigator.ClearSearchOnPop(Route.ModuleSearchResults) { moduleViewModel.dispatch(ModuleUiAction.Search("")) }
        ModuleSearchResults(
            modules,
            onEdit = { navigator.open(Route.ModuleSearch) },
            onWebUi = onWebUi,
            onExecute = { navigator.open(Route.ModuleAction(it.dirId)) },
            onAddShortcut = { module, type -> navigator.open(Route.ModuleShortcutAdd(module.id, type)) },
            moduleIcons = installedModuleIcons(),
            onModuleClick = { navigator.open(Route.Module(it)) },
            onBack = navigator::back,
        )
    }
}
