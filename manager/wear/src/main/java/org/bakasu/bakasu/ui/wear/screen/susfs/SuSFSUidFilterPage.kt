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
import org.bakasu.bakasu.ui.viewmodel.SuSFSCommandReply
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiEvent
import org.bakasu.bakasu.ui.viewmodel.SuSFSViewModel
import org.bakasu.bakasu.ui.wear.OperationsPanel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.DescriptionText
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.NoticeDialog
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR

enum class SuSFSCapability { Supported, Missing, Unknown }

enum class SuSFSUidFilter(val info: SuSFSDescription, val feature: String) {
    Priority(SuSFSDescription.PriorityUid, "CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER"),
    Path(SuSFSDescription.PathUid, "CONFIG_KSU_SUSFS_SUS_PATH"),
    ;

    fun capability(enabledFeatures: String?): SuSFSCapability {
        val lines = enabledFeatures.orEmpty().lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        if (lines.isEmpty() || lines.any { !it.matches(Regex("CONFIG_KSU_SUSFS_[A-Z0-9_]+")) }) return SuSFSCapability.Unknown
        return if (feature in lines) SuSFSCapability.Supported else SuSFSCapability.Missing
    }

    fun command(packages: Set<String>, capability: SuSFSCapability): ((SuSFSCommandReply) -> SuSFSUiAction)? {
        if (capability != SuSFSCapability.Supported) return null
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

private data class SuSFSUidSelection(val saved: Set<String>, val selected: Set<String> = saved) {
    fun unavailablePackages(apps: List<SuSFSUidFilterApp>): List<String> = ((saved + selected) - apps.map { it.packageName }.toSet()).sorted()
    fun toggle(packageName: String): SuSFSUidSelection = copy(selected = if (packageName in selected) selected - packageName else selected + packageName)
}

@Composable
fun SuSFSUidFilterPage(filter: SuSFSUidFilter, config: SuSFSConfig, viewModel: SuSFSViewModel, busy: Boolean, onBack: () -> Unit, onSubmit: ((SuSFSCommandReply) -> SuSFSUiAction, SuSFSUidSession) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.SuSFSUidFilter(filter.name))
    var selected by rememberSaveable { mutableStateOf(filter.selected(config).toList()) }
    val selection = SuSFSUidSelection(filter.selected(config), selected.toSet())
    val unavailablePackages = selection.unavailablePackages(state.uidFilterApps)
    val capability = filter.capability(state.statusInfo?.enabledFeatures)
    val command = filter.command(selection.selected, capability)
    var loadFailed by remember { mutableStateOf(false) }
    var loadFailureReason by remember { mutableStateOf("") }
    val session = remember { SuSFSUidSession() }
    DisposableEffect(session) {
        session.active = true
        onDispose { session.active = false }
    }
    LaunchedEffect(viewModel, capability) {
        if (capability == SuSFSCapability.Supported) viewModel.dispatch(SuSFSUiAction.LoadUidFilterApps)
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            if (it is SuSFSUiEvent.Error) {
                loadFailed = true
                loadFailureReason = it.message
            }
        }
    }
    val loadingApps = capability == SuSFSCapability.Supported && !state.uidFilterAppsLoaded && !loadFailed
    val canRetry = capability == SuSFSCapability.Supported && loadFailed && !state.uidFilterAppsLoaded
    val retry = {
        loadFailed = false
        loadFailureReason = ""
        viewModel.dispatch(SuSFSUiAction.LoadUidFilterApps)
    }
    val operations = Route.SuSFSUidFilter(filter.name).susfsOperations(canRetryUidLoad = canRetry)
    val emptyHint = if (operations != null) stringResource(AppR.string.wear_susfs_empty_entries_hint) else null
    val capabilityTitle = stringResource(if (capability == SuSFSCapability.Missing) AppR.string.wear_susfs_capability_missing_title else AppR.string.wear_susfs_capability_unknown_title)
    val capabilityNotice = rememberCustomDialog { dismiss ->
        NoticeDialog(
            visible = true,
            onDismissRequest = dismiss,
            icon = { DialogIcon(Icons.Rounded.Warning) },
            title = { Text(capabilityTitle) },
            text = { Text(stringResource(if (capability == SuSFSCapability.Missing) AppR.string.wear_susfs_capability_missing else AppR.string.wear_susfs_capability_unknown, filter.feature)) },
            confirmLabel = stringResource(R.string.confirm),
        )
    }
    SubNavigation(
        navigator,
        operationsFor = { it.susfsOperations(canRetryUidLoad = canRetry) },
        operationsContent = { operations, close, closing ->
            OperationsPanel(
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
        ScreenList(
            isLoading = busy || loadingApps,
            isBusy = busy || loadingApps,
            onBack = onBack,
            onOpenPanel = operations?.let { { navigator.open(it) } },
            hasOperationsPanel = operations != null,
            panelLabel = stringResource(AppR.string.wear_operations),
            confirmLabel = stringResource(if (canRetry) R.string.network_retry else AppR.string.wear_susfs_apply_save),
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
            item { PageHeader(spec, stringResource(filter.info.title)) }
            if (capability != SuSFSCapability.Supported) {
                item {
                    SettingsJumpPageWidget(
                        spec,
                        capabilityTitle,
                        capabilityNotice::show,
                        icon = Icons.Rounded.Warning,
                        description = stringResource(AppR.string.wear_tap_to_view),
                    )
                }
            }
            if (capability == SuSFSCapability.Supported) {
                if (!state.uidFilterAppsLoaded && loadFailed) {
                    item {
                        LoadFailureContent(spec, loadFailureReason.ifBlank { stringResource(AppR.string.wear_susfs_uid_load_failed_reason) })
                    }
                }
                if (state.uidFilterAppsLoaded && state.uidFilterApps.isEmpty() && unavailablePackages.isEmpty()) {
                    item { EmptyState(spec, Icons.Rounded.Security, stringResource(R.string.no_apps_found), hint = emptyHint) }
                }
                lazySegmentedColumn(unavailablePackages, { it }) { packageName ->
                    SettingsSwitchWidget(spec, packageName, packageName in selection.selected, {
                        selected = selection.toggle(packageName).selected.toList()
                    }, enabled = !busy, largeIcon = true, iconContent = {
                        PackageIcon(packageName = packageName, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
                    }, secondaryLabel = stringResource(AppR.string.wear_susfs_uid_unavailable))
                }
                lazySegmentedColumn(state.uidFilterApps, { it.packageName }) { app ->
                    SettingsSwitchWidget(spec, app.label, app.packageName in selection.selected, {
                        selected = selection.toggle(app.packageName).selected.toList()
                    }, enabled = !busy, largeIcon = true, iconContent = {
                        PackageIcon(packageName = app.packageName, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
                    }, secondaryLabel = app.packageName)
                }
            }
            filter.info.paragraphs.forEach { paragraph ->
                item(key = paragraph) { DescriptionText(spec, stringResource(paragraph)) }
            }
        }
    }
}
