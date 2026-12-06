package org.bakasu.bakasu.ui.wear.screen.susfs

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.SuSFSConfig
import org.bakasu.bakasu.domain.model.SuSFSUidFilterApp
import org.bakasu.bakasu.ui.component.PackageIcon
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiEvent
import org.bakasu.bakasu.ui.viewmodel.SuSFSViewModel
import org.bakasu.bakasu.ui.wear.WearOperationsPanel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearDescriptionText
import org.bakasu.bakasu.ui.wear.component.WearDialogIcon
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearNoticeDialog
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.wear.R as WearR

internal enum class WearSuSFSCapability { Supported, Missing, Unknown }

internal enum class WearSuSFSUidFilter(val info: WearSuSFSDescription, val feature: String) {
    Priority(WearSuSFSDescription.PriorityUid, "CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER"),
    Path(WearSuSFSDescription.PathUid, "CONFIG_KSU_SUSFS_SUS_PATH"),
    ;

    fun capability(enabledFeatures: String?): WearSuSFSCapability {
        val lines = enabledFeatures.orEmpty().lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        if (lines.isEmpty() || lines.any { !it.matches(Regex("CONFIG_KSU_SUSFS_[A-Z0-9_]+")) }) return WearSuSFSCapability.Unknown
        return if (feature in lines) WearSuSFSCapability.Supported else WearSuSFSCapability.Missing
    }

    fun command(packages: Set<String>, capability: WearSuSFSCapability): WearSuSFSCommand? {
        if (capability != WearSuSFSCapability.Supported) return null
        return { reply ->
            when (this) {
                Priority -> SuSFSUiAction.SetPriorityUidFilter(packages, reply)
                Path -> SuSFSUiAction.SetSusPathUidFilter(packages, reply)
            }
        }
    }

    fun selected(config: SuSFSConfig): Set<String> = when (this) {
        Priority -> config.priority_uid_filter
        Path -> config.sus_path_uid_filter
    }
}

internal data class WearSuSFSUidSelection(val saved: Set<String>, val selected: Set<String> = saved) {
    fun unavailablePackages(apps: List<SuSFSUidFilterApp>): List<String> = ((saved + selected) - apps.map { it.packageName }.toSet()).sorted()
    fun toggle(packageName: String): WearSuSFSUidSelection = copy(selected = if (packageName in selected) selected - packageName else selected + packageName)
    fun completed(success: Boolean): WearSuSFSUidSelection = if (success) copy(saved = selected) else this
}

@Composable
internal fun WearSuSFSUidFilterPage(filter: WearSuSFSUidFilter, config: SuSFSConfig, viewModel: SuSFSViewModel, busy: Boolean, onBack: () -> Unit, onSubmit: (WearSuSFSCommand, WearSuSFSUidSession) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.SuSFSUidFilter(filter.name))
    var selected by rememberSaveable { mutableStateOf(filter.selected(config).toList()) }
    val selection = WearSuSFSUidSelection(filter.selected(config), selected.toSet())
    val unavailablePackages = selection.unavailablePackages(state.uidFilterApps)
    val capability = filter.capability(state.statusInfo?.enabledFeatures)
    val command = filter.command(selection.selected, capability)
    var loadFailed by remember { mutableStateOf(false) }
    var loadFailureReason by remember { mutableStateOf("") }
    val session = remember { WearSuSFSUidSession() }
    DisposableEffect(session) {
        session.active = true
        onDispose { session.active = false }
    }
    LaunchedEffect(viewModel, capability) {
        if (capability == WearSuSFSCapability.Supported) viewModel.dispatch(SuSFSUiAction.LoadUidFilterApps)
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            if (it is SuSFSUiEvent.Error) {
                loadFailed = true
                loadFailureReason = it.message
            }
        }
    }
    val loadingApps = capability == WearSuSFSCapability.Supported && !state.uidFilterAppsLoaded && !loadFailed
    val canRetry = capability == WearSuSFSCapability.Supported && loadFailed && !state.uidFilterAppsLoaded
    val retry = {
        loadFailed = false
        loadFailureReason = ""
        viewModel.dispatch(SuSFSUiAction.LoadUidFilterApps)
    }
    val operations = WearRoute.SuSFSUidFilter(filter.name).suSFSOperations(canRetryUidLoad = canRetry)
    val emptyHint = if (operations != null) stringResource(WearR.string.wear_susfs_empty_entries_hint) else null
    val capabilityTitle = stringResource(if (capability == WearSuSFSCapability.Missing) WearR.string.wear_susfs_capability_missing_title else WearR.string.wear_susfs_capability_unknown_title)
    val capabilityNotice = rememberCustomDialog { dismiss ->
        WearNoticeDialog(
            visible = true,
            onDismissRequest = dismiss,
            icon = { WearDialogIcon(Icons.Rounded.Warning) },
            title = { Text(capabilityTitle) },
            text = { Text(stringResource(if (capability == WearSuSFSCapability.Missing) WearR.string.wear_susfs_capability_missing else WearR.string.wear_susfs_capability_unknown, filter.feature)) },
            confirmLabel = stringResource(R.string.confirm),
        )
    }
    WearSubNavigation(
        navigator,
        operationsFor = { it.suSFSOperations(canRetryUidLoad = canRetry) },
        operationsContent = { operations, close, closing ->
            WearOperationsPanel(
                page = operations.page,
                susfsSection = operations.susfsSection,
                onBack = close,
                onClosing = closing,
                onOpen = navigator::open,
                isBusy = busy || loadingApps,
                onRetry = retry.takeIf { canRetry },
            )
        },
    ) {
        WearList(
            isLoading = busy || loadingApps,
            isBusy = busy || loadingApps,
            onBack = onBack,
            onOpenPanel = operations?.let { { navigator.open(it) } },
            hasOperationsPanel = operations != null,
            panelLabel = stringResource(WearR.string.wear_operations),
            confirmLabel = stringResource(if (canRetry) R.string.network_retry else WearR.string.wear_susfs_apply_save),
            confirmIcon = if (canRetry) Icons.Rounded.Refresh else Icons.Rounded.Save,
            confirmEnabled = !busy && (canRetry || config.enabled && command != null && state.uidFilterAppsLoaded && selection.selected != selection.saved),
            onConfirm = when {
                canRetry -> retry

                command == null -> null

                else -> {
                    {
                        if (config.enabled && state.uidFilterAppsLoaded && !busy) {
                            onSubmit(command, session)
                        }
                    }
                }
            },
        ) { spec ->
            item { WearPageHeader(spec, stringResource(filter.info.title)) }
            if (capability != WearSuSFSCapability.Supported) {
                item {
                    WearSettingsJumpPageWidget(
                        spec,
                        capabilityTitle,
                        capabilityNotice::show,
                        icon = Icons.Rounded.Warning,
                        description = stringResource(WearR.string.wear_tap_to_view),
                    )
                }
            }
            if (capability == WearSuSFSCapability.Supported) {
                if (!state.uidFilterAppsLoaded && loadFailed) {
                    item {
                        WearLoadFailureContent(spec, loadFailureReason.ifBlank { stringResource(WearR.string.wear_susfs_uid_load_failed_reason) })
                    }
                }
                if (state.uidFilterAppsLoaded && state.uidFilterApps.isEmpty() && unavailablePackages.isEmpty()) {
                    item { WearEmptyState(spec, Icons.Rounded.Security, stringResource(R.string.no_apps_found), hint = emptyHint) }
                }
                LazySegmentedColumn(unavailablePackages, { it }) { packageName ->
                    WearSettingsSwitchWidget(spec, packageName, packageName in selection.selected, {
                        selected = selection.toggle(packageName).selected.toList()
                    }, enabled = !busy, largeIcon = true, iconContent = {
                        PackageIcon(packageName = packageName, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
                    }, secondaryLabel = stringResource(WearR.string.wear_susfs_uid_unavailable))
                }
                LazySegmentedColumn(state.uidFilterApps, { it.packageName }) { app ->
                    WearSettingsSwitchWidget(spec, app.label, app.packageName in selection.selected, {
                        selected = selection.toggle(app.packageName).selected.toList()
                    }, enabled = !busy, largeIcon = true, iconContent = {
                        PackageIcon(packageName = app.packageName, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
                    }, secondaryLabel = app.packageName)
                }
            }
            filter.info.paragraphs.forEach { paragraph ->
                item(key = paragraph) { WearDescriptionText(spec, stringResource(paragraph)) }
            }
        }
    }
}
