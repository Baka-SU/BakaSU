package org.bakasu.bakasu.ui.wear.screen.settings

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.byValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.DynamicManagerApp
import org.bakasu.bakasu.domain.model.DynamicManagerConfig
import org.bakasu.bakasu.domain.model.UmountPath
import org.bakasu.bakasu.ui.component.PackageIcon
import org.bakasu.bakasu.ui.screen.main.UninstallType
import org.bakasu.bakasu.ui.screen.toUmountFlagName
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerOperation
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiAction
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiEvent
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiState
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerScreenViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiAction
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiEvent
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiState
import org.bakasu.bakasu.ui.viewmodel.managerSourceLabel
import org.bakasu.bakasu.ui.wear.DynamicManagerRoute
import org.bakasu.bakasu.ui.wear.Navigator
import org.bakasu.bakasu.ui.wear.OperationsPage
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.Badge
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.ModuleInfoCard
import org.bakasu.bakasu.ui.wear.component.ModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SearchPage
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberSearchSubmission
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinActivityViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AdvancedSettingsEffects(navigator: Navigator, onChanged: () -> Unit) {
    if (Route.Umount in navigator.backStack) {
        val viewModel = koinActivityViewModel<UmountManagerScreenViewModel>()
        LaunchedEffect(viewModel) { viewModel.dispatch(UmountManagerUiAction.Refresh()) }
    }
    if (navigator.backStack.none { it is DynamicManagerRoute }) return
    val viewModel = koinActivityViewModel<DynamicManagerViewModel>()
    if (Route.DynamicManagerApps in navigator.backStack) {
        LaunchedEffect(viewModel) {
            if (Route.DynamicManagerSearchResults !in navigator.backStack) viewModel.dispatch(DynamicManagerUiAction.Search(""))
        }
    }
    val context = LocalContext.current
    val setSuccess = stringResource(R.string.dynamic_manager_set_success)
    val clearSuccess = stringResource(R.string.dynamic_manager_disabled_success)
    val setFailed = stringResource(R.string.dynamic_manager_set_failed)
    val clearFailed = stringResource(R.string.dynamic_manager_clear_failed)
    LaunchedEffect(viewModel) {
        viewModel.dispatch(DynamicManagerUiAction.Load)
        viewModel.events.collect { event ->
            if (event !is DynamicManagerUiEvent.OperationCompleted) return@collect
            val message = when (event.operation) {
                DynamicManagerOperation.Set -> if (event.success) setSuccess else setFailed
                DynamicManagerOperation.Clear -> if (event.success) clearSuccess else clearFailed
            }
            makeText(context, message, LENGTH_SHORT).show()
            if (event.success) onChanged()
        }
    }
}

@Composable
fun DynamicManagerPage(
    state: DynamicManagerUiState,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    onClear: () -> Unit,
) {
    val clear = rememberConfirmDialog(
        stringResource(R.string.dynamic_manager_clear_confirm_title),
        stringResource(R.string.dynamic_manager_clear_confirm_message),
        destructive = true,
        onConfirm = onClear,
    )
    ScreenList(isLoading = state.isLoading || state.isSubmitting, onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(R.string.dynamic_manager_title)) }
        item { SectionHeader(spec, stringResource(R.string.dynamic_manager_current_status)) }
        item {
            ModuleInfoCard(spec) {
                InfoRow(
                    Icons.Rounded.Settings,
                    stringResource(AppR.string.wear_manager_status),
                    state.config?.takeIf { it.isValid }?.let { stringResource(R.string.dynamic_manager_enabled_summary, it.size.toString()) }
                        ?: stringResource(R.string.dynamic_manager_disabled),
                    largeIcon = true,
                )
            }
        }
        item {
            ModuleInfoCard(spec) {
                InfoRow(
                    Icons.Rounded.Fingerprint,
                    stringResource(R.string.signature_hash),
                    state.config?.hash?.ifBlank { null } ?: stringResource(R.string.unknown),
                    largeIcon = true,
                )
            }
        }
        item { SectionHeader(spec, stringResource(AppR.string.wear_operations)) }
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.dynamic_manager_manual_config),
                { onOpen(Route.DynamicManagerManual) },
                icon = Icons.Rounded.Settings,
                description = stringResource(R.string.dynamic_manager_manual_config_summary),
                largeIcon = true,
            )
        }
        item { SettingsJumpPageWidget(spec, stringResource(R.string.search_apps), { onOpen(Route.DynamicManagerApps) }, icon = Icons.Rounded.Apps, largeIcon = true) }
        item { ActionButton(spec, Icons.Rounded.Delete, stringResource(R.string.dynamic_manager_clear_config), clear::show, largeIcon = true) }
    }
}

@Composable
fun DynamicManagerManualPage(
    state: DynamicManagerUiState,
    onBack: () -> Unit,
    onSave: (Int, String) -> Unit,
) {
    var size by rememberSaveable { mutableStateOf("") }
    var hash by rememberSaveable { mutableStateOf("") }
    val config = DynamicManagerConfig(size.toIntOrNull() ?: 0, hash)
    val hashError = config.hash.isNotEmpty() && !config.hasValidHashLength
    val grant = rememberConfirmDialog(
        stringResource(R.string.dynamic_manager_grant_confirm_title),
        stringResource(R.string.dynamic_manager_grant_confirm_message),
    ) {
        onSave(config.size, config.hash)
    }
    ScreenList(
        isLoading = state.isLoading || state.isSubmitting,
        onBack = onBack,
        onConfirm = grant::show,
        confirmLabel = stringResource(AppR.string.wear_save_configuration),
        confirmEnabled = !state.isSubmitting && config.isValid,
    ) { spec ->
        item { PageHeader(spec, stringResource(R.string.dynamic_manager_manual_config)) }
        item { SectionHeader(spec, stringResource(AppR.string.wear_signature_information)) }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(R.string.signature_size),
                size,
                { size = it },
                inputTransformation = InputTransformation.byValue { _, input -> DynamicManagerConfig.signatureSizeInput(input.toString()) },
                icon = Icons.Rounded.FormatSize,
                keyboardType = KeyboardType.Number,
            )
        }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(R.string.signature_hash),
                hash,
                { hash = it },
                inputTransformation = InputTransformation.byValue { _, input -> DynamicManagerConfig.signatureHashInput(input.toString()) },
                icon = Icons.Rounded.Fingerprint,
                errorHint = if (hashError) stringResource(R.string.hash_must_be_64_chars) else null,
            )
        }
    }
}

@Composable
fun DynamicManagerAppsPage(
    state: DynamicManagerUiState,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit,
    onRetry: () -> Unit,
    onClear: () -> Unit,
    onSelect: (DynamicManagerApp) -> Unit,
) {
    var pending by remember { mutableStateOf<DynamicManagerApp?>(null) }
    val grant = rememberConfirmDialog(
        stringResource(R.string.dynamic_manager_grant_confirm_title),
        stringResource(R.string.dynamic_manager_grant_confirm_message),
    ) {
        pending?.let(onSelect)
        pending = null
    }
    val clear = rememberConfirmDialog(
        stringResource(R.string.dynamic_manager_clear_confirm_title),
        stringResource(R.string.dynamic_manager_clear_confirm_message),
        destructive = true,
        onConfirm = onClear,
    )
    ScreenList(
        pageTitle = stringResource(R.string.search_apps),
        isLoading = state.isLoading || state.isSubmitting,
        isRefreshing = state.isRefreshing && !state.isLoading,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = true,
        panelLabel = stringResource(AppR.string.wear_operations),
        onBack = onBack,
        onConfirm = onRetry.takeIf { state.loadFailed },
        confirmLabel = if (state.loadFailed) stringResource(R.string.network_retry) else null,
        confirmEnabled = !state.isRefreshing,
    ) { spec ->
        if (state.loadFailed) {
            item { LoadFailureContent(spec, stringResource(R.string.operation_failed)) }
        } else if (state.apps.isEmpty()) {
            item {
                EmptyState(
                    spec,
                    if (state.search.isNotBlank()) {
                        Icons.Rounded.SearchOff
                    } else {
                        Icons.Rounded.Apps
                    },
                    stringResource(
                        if (state.search.isNotBlank()) {
                            R.string.search_no_any_match
                        } else {
                            R.string.no_apps_found
                        },
                    ),
                )
            }
        }
        lazySegmentedColumn(if (state.loadFailed) emptyList() else state.apps, { it.packageName }) { app ->
            val source = app.managerSourceLabel()?.let { stringResource(it) }
            SettingsSwitchWidget(
                spec,
                label = app.label,
                checked = app.isSelected || !app.isChangeable,
                onCheckedChange = { checked ->
                    if (checked) {
                        pending = app
                        grant.show()
                    } else if (app.isSelected) {
                        clear.show()
                    }
                },
                secondaryLabelContent = {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        AutoMarqueeText(app.packageName)
                        if (source != null) {
                            Badge(
                                stringResource(AppR.string.wear_managed_by, source),
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = LocalContentColor.current,
                                marquee = true,
                            )
                        }
                    }
                },

                enabled = app.isChangeable && !state.isSubmitting,
                iconContent = {
                    Box(Modifier.size(ButtonDefaults.LargeIconSize)) {
                        Icon(Icons.Rounded.Apps, null, Modifier.fillMaxSize())
                        PackageIcon(app.packageName, null, Modifier.fillMaxSize())
                    }
                },
                largeIcon = true,
            )
        }
    }
}

private enum class UmountInput { Path, Flags }

@Composable
fun UmountPage(viewModel: UmountManagerScreenViewModel, onBack: () -> Unit, onOpenPanel: (() -> Unit)?, query: String = "", onEditSearch: (() -> Unit)? = null) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var result by remember { mutableStateOf<Int?>(null) }
    val active by rememberUpdatedState(LocalScreenIsActive.current)
    FeedbackEffect(result?.let { stringResource(it) }) { result = null }
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            if (it is UmountManagerUiEvent.Message && !it.added && active) result = it.message
        }
    }
    UmountPage(state, onBack, onOpenPanel, query, onEditSearch) { viewModel.dispatch(UmountManagerUiAction.Remove(it)) }
}

@Composable
private fun UmountPage(state: UmountManagerUiState, onBack: () -> Unit, onOpenPanel: (() -> Unit)?, query: String = "", onEditSearch: (() -> Unit)? = null, onRemove: (UmountPath) -> Unit) {
    var selected by remember { mutableStateOf<UmountPath?>(null) }
    val remove = rememberConfirmDialog(stringResource(R.string.delete), stringResource(R.string.confirm_delete), destructive = true) {
        selected?.let(onRemove)
        selected = null
    }
    val paths = state.umountPaths.filter { it.path.contains(query) }
    val listState = rememberTransformingLazyColumnState()
    ScreenList(
        pageTitle = stringResource(if (query.isEmpty()) R.string.umount_path_manager else AppR.string.wear_search_umount_paths),
        isLoading = state.isLoading && onEditSearch == null,
        isRefreshing = state.isRefreshing || state.isLoading && onEditSearch != null,
        onBack = onBack,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = onOpenPanel != null,
        panelLabel = stringResource(AppR.string.wear_operations),
        listState = listState,
    ) { spec ->
        if (onEditSearch != null) {
            item { ActionButton(spec, Icons.Rounded.Search, query, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
        }
        if (state.isLoading) return@ScreenList
        if (paths.isEmpty()) {
            item { EmptyState(spec, Icons.Rounded.Folder, stringResource(if (state.umountPaths.isEmpty()) R.string.no_any_umount_path else R.string.search_no_any_match)) }
        }
        items(paths, key = { it.path }) { entry ->
            ModuleSwipeActions(
                spec,
                scrolling = listState.isScrollInProgress,
                primary = IconAction(Icons.Rounded.Delete, stringResource(R.string.delete), {
                    selected = entry
                    remove.show()
                }, destructive = true),
            ) {
                InfoCard(spec, transformed = false) { InfoRow(Icons.Rounded.Folder, entry.path, entry.flags.toUmountFlagName()) }
            }
        }
    }
}

@Composable
fun AddUmountPage(onBack: () -> Unit, viewModel: UmountManagerScreenViewModel = koinViewModel()) {
    var result by remember { mutableStateOf<Int?>(null) }
    FeedbackEffect(result?.let { stringResource(it) }) { result = null }
    var submitting by rememberSaveable { mutableStateOf(false) }
    var path by rememberSaveable { mutableStateOf("") }
    var flags by rememberSaveable { mutableStateOf("0") }
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            if (it is UmountManagerUiEvent.Message && it.added && submitting) {
                submitting = false
                if (it.success) onBack() else result = it.message
            }
        }
    }
    val add = UmountManagerUiAction.Add.fromInput(path, flags)
    ScreenList(
        onBack = onBack,
        isBusy = submitting,
        confirmLabel = stringResource(R.string.add),
        confirmEnabled = !submitting && add != null,
        onConfirm = {
            if (add != null) {
                submitting = true
                viewModel.dispatch(add)
            }
        },
    ) { spec ->
        item { PageHeader(spec, stringResource(R.string.add_umount_path)) }
        lazySegmentedColumn(UmountInput.entries, { it: UmountInput -> it }, { field ->
            val isPath = field == UmountInput.Path
            SettingsTextFieldWidget(
                spec,
                stringResource(if (isPath) R.string.mount_path else R.string.umount_flags),
                if (isPath) path else flags,
                { if (isPath) path = it else flags = it },
                icon = if (isPath) Icons.Rounded.Folder else Icons.Rounded.Flag,
                keyboardType = if (isPath) KeyboardType.Text else KeyboardType.Number,
                enabled = !submitting,
            )
        })
        item {
            Text(
                stringResource(R.string.umount_flags_hint),
                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun UninstallPage(onBack: () -> Unit, onStart: (restore: Boolean) -> Unit) {
    var selected by remember { mutableStateOf(UninstallType.PERMANENT) }
    val confirm = rememberConfirmDialog(stringResource(selected.title), stringResource(selected.message), destructive = true) {
        onStart(selected == UninstallType.RESTORE_STOCK_IMAGE)
    }
    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(R.string.settings_uninstall)) }
        listOf(UninstallType.PERMANENT, UninstallType.RESTORE_STOCK_IMAGE).forEach { option ->
            item {
                val icon = if (option == UninstallType.RESTORE_STOCK_IMAGE) Icons.AutoMirrored.Rounded.Undo else Icons.Rounded.DeleteForever
                ActionButton(spec, icon, stringResource(option.title), {
                    selected = option
                    confirm.show()
                })
            }
        }
    }
}

internal fun EntryProviderScope<NavKey>.advancedSettingsEntries(navigator: Navigator, transitions: Map<String, Any>) {
    entry<Route.DynamicManager>(metadata = transitions) {
        val dynamicManagerViewModel = koinActivityViewModel<DynamicManagerViewModel>()
        val dynamicManager by dynamicManagerViewModel.uiState.collectAsStateWithLifecycle()
        DynamicManagerPage(dynamicManager, navigator::back, navigator::open) {
            dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Clear)
        }
    }
    entry<Route.DynamicManagerManual>(metadata = transitions) {
        val dynamicManagerViewModel = koinActivityViewModel<DynamicManagerViewModel>()
        val dynamicManager by dynamicManagerViewModel.uiState.collectAsStateWithLifecycle()
        DynamicManagerManualPage(dynamicManager, navigator::back) { size, hash ->
            dynamicManagerViewModel.dispatch(DynamicManagerUiAction.SetManual(size, hash))
        }
    }
    entry<Route.DynamicManagerApps>(metadata = transitions) {
        val dynamicManagerViewModel = koinActivityViewModel<DynamicManagerViewModel>()
        val dynamicManager by dynamicManagerViewModel.uiState.collectAsStateWithLifecycle()
        DynamicManagerAppsPage(dynamicManager, navigator::back, { navigator.open(Route.Operations(OperationsPage.DynamicManagerApps)) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Retry) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Clear) }) {
            dynamicManagerViewModel.dispatch(DynamicManagerUiAction.SelectApp(it))
        }
    }
    entry<Route.DynamicManagerSearch>(metadata = transitions) {
        val dynamicManagerViewModel = koinActivityViewModel<DynamicManagerViewModel>()
        val dynamicManager by dynamicManagerViewModel.uiState.collectAsStateWithLifecycle()
        key(navigator.searchInputVisit) {
            val submission = rememberSearchSubmission(navigator, Route.DynamicManagerSearch)
            SearchPage(stringResource(R.string.search_apps), "dynamic-manager", dynamicManager.search, navigator::back) {
                submission.submit(Route.DynamicManagerSearchResults, it) { query -> dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Search(query)) }
            }
        }
    }
    entry<Route.DynamicManagerSearchResults>(clazzContentKey = { it.toString() }, metadata = transitions) {
        val dynamicManagerViewModel = koinActivityViewModel<DynamicManagerViewModel>()
        val dynamicManager by dynamicManagerViewModel.uiState.collectAsStateWithLifecycle()
        navigator.ClearSearchOnPop(Route.DynamicManagerSearchResults) { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Search("")) }
        DynamicManagerAppsPage(dynamicManager, navigator::back, { navigator.open(Route.Operations(OperationsPage.DynamicManagerApps)) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Retry) }, { dynamicManagerViewModel.dispatch(DynamicManagerUiAction.Clear) }) {
            dynamicManagerViewModel.dispatch(DynamicManagerUiAction.SelectApp(it))
        }
    }
    entry<Route.AddUmount> { AddUmountPage(navigator::back, koinActivityViewModel()) }
    entry<Route.Umount> {
        UmountPage(koinActivityViewModel(), navigator::back, { navigator.open(Route.Operations(OperationsPage.Umount)) })
    }
    entry<Route.UmountSearch> {
        key(navigator.searchInputVisit) {
            val submission = rememberSearchSubmission(navigator, Route.UmountSearch)
            val query = navigator.backStack.filterIsInstance<Route.UmountSearchResults>().lastOrNull()?.query.orEmpty()
            SearchPage(stringResource(AppR.string.wear_search_umount_paths), "umount", query, navigator::back) { input ->
                submission.submit(Route.UmountSearchResults(input.trim()), input)
            }
        }
    }
    entry<Route.UmountSearchResults> { route ->
        UmountPage(koinActivityViewModel(), navigator::back, null, route.query, onEditSearch = { navigator.open(Route.UmountSearch) })
    }
}
