package org.bakasu.bakasu.ui.wear.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiState
import org.bakasu.bakasu.ui.viewmodel.UmountManagerScreenViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiAction
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiEvent
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiState
import org.bakasu.bakasu.ui.viewmodel.managerSourceLabel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearBadge
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearFeedbackEffect
import org.bakasu.bakasu.ui.wear.component.WearIconAction
import org.bakasu.bakasu.ui.wear.component.WearInfoCard
import org.bakasu.bakasu.ui.wear.component.WearInfoRow
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearModuleInfoCard
import org.bakasu.bakasu.ui.wear.component.WearModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsTextFieldWidget
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun WearDynamicManagerPage(
    state: DynamicManagerUiState,
    onBack: () -> Unit,
    onOpen: (WearRoute) -> Unit,
    onClear: () -> Unit,
) {
    val clear = rememberWearConfirmDialog(
        stringResource(R.string.dynamic_manager_clear_confirm_title),
        stringResource(R.string.dynamic_manager_clear_confirm_message),
        destructive = true,
        onConfirm = onClear,
    )
    WearList(isLoading = state.isLoading || state.isSubmitting, onBack = onBack) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.dynamic_manager_title)) }
        item { WearSectionHeader(spec, stringResource(R.string.dynamic_manager_current_status)) }
        item {
            WearModuleInfoCard(spec) {
                WearInfoRow(
                    Icons.Rounded.Settings,
                    stringResource(WearR.string.wear_manager_status),
                    state.config?.takeIf { it.isValid }?.let { stringResource(R.string.dynamic_manager_enabled_summary, it.size.toString()) }
                        ?: stringResource(R.string.dynamic_manager_disabled),
                    largeIcon = true,
                )
            }
        }
        item {
            WearModuleInfoCard(spec) {
                WearInfoRow(
                    Icons.Rounded.Fingerprint,
                    stringResource(R.string.signature_hash),
                    state.config?.hash?.ifBlank { null } ?: stringResource(R.string.unknown),
                    largeIcon = true,
                )
            }
        }
        item { WearSectionHeader(spec, stringResource(WearR.string.wear_operations)) }
        item {
            WearSettingsJumpPageWidget(
                spec,
                stringResource(R.string.dynamic_manager_manual_config),
                { onOpen(WearRoute.DynamicManagerManual) },
                icon = Icons.Rounded.Settings,
                description = stringResource(R.string.dynamic_manager_manual_config_summary),
                largeIcon = true,
            )
        }
        item { WearSettingsJumpPageWidget(spec, stringResource(R.string.search_apps), { onOpen(WearRoute.DynamicManagerApps) }, icon = Icons.Rounded.Apps, largeIcon = true) }
        item { WearActionButton(spec, Icons.Rounded.Delete, stringResource(R.string.dynamic_manager_clear_config), clear::show, largeIcon = true) }
    }
}

@Composable
internal fun WearDynamicManagerManualPage(
    state: DynamicManagerUiState,
    onBack: () -> Unit,
    onSave: (Int, String) -> Unit,
) {
    var size by rememberSaveable { mutableStateOf("") }
    var hash by rememberSaveable { mutableStateOf("") }
    val config = DynamicManagerConfig(size.toIntOrNull() ?: 0, hash)
    val hashError = config.hash.isNotEmpty() && !config.hasValidHashLength
    val grant = rememberWearConfirmDialog(
        stringResource(R.string.dynamic_manager_grant_confirm_title),
        stringResource(R.string.dynamic_manager_grant_confirm_message),
    ) {
        onSave(config.size, config.hash)
    }
    WearList(
        isLoading = state.isLoading || state.isSubmitting,
        onBack = onBack,
        onConfirm = grant::show,
        confirmLabel = stringResource(WearR.string.wear_save_configuration),
        confirmEnabled = !state.isSubmitting && config.isValid,
    ) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.dynamic_manager_manual_config)) }
        item { WearSectionHeader(spec, stringResource(WearR.string.wear_signature_information)) }
        item {
            WearSettingsTextFieldWidget(
                spec,
                stringResource(R.string.signature_size),
                size,
                { size = DynamicManagerConfig.signatureSizeInput(it) },
                icon = Icons.Rounded.FormatSize,
                keyboardType = KeyboardType.Number,
            )
        }
        item {
            WearSettingsTextFieldWidget(
                spec,
                stringResource(R.string.signature_hash),
                hash,
                { hash = DynamicManagerConfig.signatureHashInput(it) },
                icon = Icons.Rounded.Fingerprint,
                errorHint = if (hashError) stringResource(R.string.hash_must_be_64_chars) else null,
            )
        }
    }
}

@Composable
internal fun WearDynamicManagerAppsPage(
    state: DynamicManagerUiState,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit,
    onRetry: () -> Unit,
    onClear: () -> Unit,
    onSelect: (DynamicManagerApp) -> Unit,
) {
    var pending by remember { mutableStateOf<DynamicManagerApp?>(null) }
    val grant = rememberWearConfirmDialog(
        stringResource(R.string.dynamic_manager_grant_confirm_title),
        stringResource(R.string.dynamic_manager_grant_confirm_message),
    ) {
        pending?.let(onSelect)
        pending = null
    }
    val clear = rememberWearConfirmDialog(
        stringResource(R.string.dynamic_manager_clear_confirm_title),
        stringResource(R.string.dynamic_manager_clear_confirm_message),
        destructive = true,
        onConfirm = onClear,
    )
    WearList(
        pageTitle = stringResource(R.string.search_apps),
        isLoading = state.isLoading || state.isSubmitting,
        isRefreshing = state.isRefreshing && !state.isLoading,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = true,
        panelLabel = stringResource(WearR.string.wear_operations),
        onBack = onBack,
        onConfirm = onRetry.takeIf { state.loadFailed },
        confirmLabel = if (state.loadFailed) stringResource(R.string.network_retry) else null,
        confirmEnabled = !state.isRefreshing,
    ) { spec ->
        if (state.loadFailed) {
            item { WearLoadFailureContent(spec, stringResource(R.string.operation_failed)) }
        } else if (state.apps.isEmpty()) {
            item {
                WearEmptyState(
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
        LazySegmentedColumn(if (state.loadFailed) emptyList() else state.apps, { it.packageName }) { app ->
            val source = app.managerSourceLabel()?.let { stringResource(it) }
            WearSettingsSwitchWidget(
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
                        WearAutoMarqueeText(app.packageName)
                        if (source != null) {
                            WearBadge(
                                stringResource(WearR.string.wear_managed_by, source),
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
internal fun WearUmountPage(viewModel: UmountManagerScreenViewModel, onBack: () -> Unit, onOpenPanel: (() -> Unit)?, query: String = "", onEditSearch: (() -> Unit)? = null) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var result by remember { mutableStateOf<String?>(null) }
    val active by rememberUpdatedState(LocalScreenIsActive.current)
    WearFeedbackEffect(result) { result = null }
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            if (it is UmountManagerUiEvent.Message && !it.added && active) result = it.message
        }
    }
    WearUmountPage(state, onBack, onOpenPanel, query, onEditSearch) { viewModel.dispatch(UmountManagerUiAction.Remove(it)) }
}

@Composable
internal fun WearUmountPage(state: UmountManagerUiState, onBack: () -> Unit, onOpenPanel: (() -> Unit)?, query: String = "", onEditSearch: (() -> Unit)? = null, onRemove: (UmountPath) -> Unit) {
    var selected by remember { mutableStateOf<UmountPath?>(null) }
    val remove = rememberWearConfirmDialog(stringResource(R.string.delete), stringResource(R.string.confirm_delete), destructive = true) {
        selected?.let(onRemove)
        selected = null
    }
    val paths = state.umountPaths.filter { it.path.contains(query) }
    val listState = rememberTransformingLazyColumnState()
    WearList(
        pageTitle = stringResource(if (query.isEmpty()) R.string.umount_path_manager else WearR.string.wear_search_umount_paths),
        isLoading = state.isLoading && onEditSearch == null,
        isRefreshing = state.isRefreshing || state.isLoading && onEditSearch != null,
        onBack = onBack,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = onOpenPanel != null,
        panelLabel = stringResource(WearR.string.wear_operations),
        listState = listState,
    ) { spec ->
        if (onEditSearch != null) {
            item { WearActionButton(spec, Icons.Rounded.Search, query, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
        }
        if (state.isLoading) return@WearList
        if (paths.isEmpty()) {
            item { WearEmptyState(spec, Icons.Rounded.Folder, stringResource(if (state.umountPaths.isEmpty()) R.string.no_any_umount_path else R.string.search_no_any_match)) }
        }
        items(paths, key = { it.path }) { entry ->
            WearModuleSwipeActions(
                spec,
                scrolling = listState.isScrollInProgress,
                primary = WearIconAction(Icons.Rounded.Delete, stringResource(R.string.delete), {
                    selected = entry
                    remove.show()
                }, destructive = true),
            ) {
                WearInfoCard(spec, transformed = false) { WearInfoRow(Icons.Rounded.Folder, entry.path, entry.flags.toUmountFlagName()) }
            }
        }
    }
}

@Composable
internal fun WearAddUmountPage(onBack: () -> Unit, viewModel: UmountManagerScreenViewModel = koinViewModel()) {
    var result by remember { mutableStateOf<String?>(null) }
    WearFeedbackEffect(result) { result = null }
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
    WearList(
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
        item { WearPageHeader(spec, stringResource(R.string.add_umount_path)) }
        SegmentedColumn(UmountInput.entries, { it }) { field ->
            val isPath = field == UmountInput.Path
            WearSettingsTextFieldWidget(
                spec,
                stringResource(if (isPath) R.string.mount_path else R.string.umount_flags),
                if (isPath) path else flags,
                { if (isPath) path = it else flags = it },
                icon = if (isPath) Icons.Rounded.Folder else Icons.Rounded.Flag,
                keyboardType = if (isPath) KeyboardType.Text else KeyboardType.Number,
                enabled = !submitting,
            )
        }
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

/** Permanent uninstall or restoring the stock image; [onStart] receives whether it restores. */
@Composable
internal fun WearUninstallPage(onBack: () -> Unit, onStart: (restore: Boolean) -> Unit) {
    var selected by remember { mutableStateOf(UninstallType.PERMANENT) }
    val confirm = rememberWearConfirmDialog(stringResource(selected.title), stringResource(selected.message), destructive = true) {
        onStart(selected == UninstallType.RESTORE_STOCK_IMAGE)
    }
    WearList(onBack = onBack) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.settings_uninstall)) }
        listOf(UninstallType.PERMANENT, UninstallType.RESTORE_STOCK_IMAGE).forEach { option ->
            item {
                val icon = if (option == UninstallType.RESTORE_STOCK_IMAGE) Icons.Rounded.Undo else Icons.Rounded.DeleteForever
                WearActionButton(spec, icon, stringResource(option.title), {
                    selected = option
                    confirm.show()
                })
            }
        }
    }
}
