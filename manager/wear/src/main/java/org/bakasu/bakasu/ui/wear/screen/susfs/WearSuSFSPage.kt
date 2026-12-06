package org.bakasu.bakasu.ui.wear.screen.susfs

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.util.ActivityResumeEffect
import org.bakasu.bakasu.ui.viewmodel.SuSFSCommandReply
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiEvent
import org.bakasu.bakasu.ui.viewmodel.SuSFSViewModel
import org.bakasu.bakasu.ui.viewmodel.awaitSuSFSBoolean
import org.bakasu.bakasu.ui.viewmodel.awaitSuSFSConfig
import org.bakasu.bakasu.ui.viewmodel.awaitSuSFSStatusInfo
import org.bakasu.bakasu.ui.wear.WearOperationsPage
import org.bakasu.bakasu.ui.wear.WearOperationsPanel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearDialogIcon
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearFeedbackEffect
import org.bakasu.bakasu.ui.wear.component.WearInfoCard
import org.bakasu.bakasu.ui.wear.component.WearInfoRow
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearNoticeDialog
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearRefreshItem
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.viewmodel.koinViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

internal enum class WearSuSFSSection(val title: Int, val icon: ImageVector) {
    Standard(R.string.susfs_tab_standard, Icons.Rounded.Tune),
    Path(R.string.susfs_tab_sus_path, Icons.Rounded.Folder),
    Kstat(R.string.susfs_tab_sus_kstat, Icons.Rounded.Storage),
    Redirect(R.string.susfs_tab_open_redirect, Icons.Rounded.AltRoute),
    Map(R.string.susfs_tab_sus_map, Icons.Rounded.Map),
}

internal typealias WearSuSFSCommand = (SuSFSCommandReply) -> SuSFSUiAction

internal val WearSuSFSWarningBottomPadding = 8.dp

@Composable
internal fun WearSuSFSPage(onBack: () -> Unit) {
    val viewModel = koinViewModel<SuSFSViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.SuSFS)
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var pendingImport by rememberSaveable { mutableStateOf("") }
    val resources = LocalResources.current
    val failed = stringResource(WearR.string.wear_susfs_incomplete)
    val succeeded = stringResource(WearR.string.wear_susfs_applied)
    val noData = stringResource(R.string.susfs_status_no_data)
    val batchResult = stringResource(R.string.susfs_entry_import_success)
    val backupFileName = stringResource(WearR.string.wear_susfs_backup_file_name)
    val config = state.config
    val operationsBusy = busy || state.isLoading || state.isRefreshing || refreshing

    suspend fun refresh() {
        if (busy || refreshing) return
        refreshing = true
        try {
            awaitSuSFSConfig(viewModel) { SuSFSUiAction.Refresh(it) }
            awaitSuSFSStatusInfo(viewModel, forceRefresh = true)
        } finally {
            refreshing = false
        }
    }

    fun submit(command: WearSuSFSCommand, onSuccess: () -> Unit = {}) {
        if (busy) return
        busy = true
        result = null
        scope.launch {
            try {
                var feedbackResource = R.string.susfs_operation_failed
                var failureResource = WearR.string.wear_susfs_incomplete
                submitWearSuSFS(
                    execute = {
                        awaitSuSFSBoolean(viewModel) { reply ->
                            command(reply).also {
                                feedbackResource = it.wearFeedbackResource(true)
                                failureResource = it.wearFeedbackResource(false)
                            }
                        }
                    },
                    refresh = { awaitSuSFSConfig(viewModel) { SuSFSUiAction.Load(it) } },
                    onResult = { result = resources.getString(if (it) feedbackResource else failureResource) },
                    onSuccess = onSuccess,
                )
            } finally {
                busy = false
            }
        }
    }

    fun addEntries(commands: List<WearSuSFSCommand>) {
        if (busy || commands.isEmpty()) return
        busy = true
        result = null
        scope.launch {
            try {
                var successCount = 0
                commands.forEach { if (awaitSuSFSBoolean(viewModel, it)) successCount++ }
                if (successCount > 0) awaitSuSFSConfig(viewModel) { SuSFSUiAction.Load(it) }
                val failCount = commands.size - successCount
                result = if (commands.size > 1) {
                    resources.getString(if (failCount > 0) WearR.string.wear_susfs_batch_incomplete else WearR.string.wear_susfs_batch_effect, batchResult.format(successCount, failCount))
                } else if (failCount == 0) {
                    succeeded
                } else {
                    failed
                }
                if (failCount == 0 && navigator.top is WearRoute.SuSFSAdd) navigator.back()
            } finally {
                busy = false
            }
        }
    }

    WearFeedbackEffect(result) { result = null }
    ActivityResumeEffect(viewModel) { refresh() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { if (it is SuSFSUiEvent.Error) result = it.message.ifBlank { failed } }
    }
    LaunchedEffect(config?.enabled) {
        if (config?.enabled == false && navigator.backStack.any { it is WearRoute.SuSFSSection }) {
            while (navigator.backStack.size > 1) navigator.back()
        }
    }
    val confirmImport = rememberWearConfirmDialog(
        stringResource(R.string.susfs_backup_import_confirm_title),
        stringResource(R.string.susfs_backup_import_confirm_message),
    ) {
        submit({ SuSFSUiAction.ImportConfig(pendingImport, it) })
    }
    val restore = rememberWearConfirmDialog(
        stringResource(R.string.susfs_backup_restore_default),
        stringResource(R.string.susfs_backup_restore_default_desc),
    ) {
        submit({ SuSFSUiAction.RestoreDefault(it) })
    }
    fun importSelected(uri: String) {
        pendingImport = uri
        confirmImport.show()
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) submit({ SuSFSUiAction.ExportConfig(uri.toString(), it) })
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) importSelected(uri.toString())
    }

    fun launchPicker(export: Boolean) {
        runCatching {
            if (export) exportLauncher.launch(backupFileName) else importLauncher.launch(arrayOf("application/json"))
        }.onFailure { result = resources.getString(R.string.susfs_operation_failed) }
    }
    val statusContent: @Composable () -> Unit = {
        val disabledNotice = rememberCustomDialog { dismiss ->
            WearNoticeDialog(
                visible = true,
                onDismissRequest = dismiss,
                icon = { WearDialogIcon(Icons.Rounded.Warning) },
                title = { Text(stringResource(WearR.string.wear_susfs_disabled_title)) },
                text = { Text(stringResource(R.string.susfs_config_disable_warning)) },
                confirmLabel = stringResource(R.string.confirm),
            )
        }
        WearList(
            isLoading = state.isLoading || busy,
            isRefreshing = refreshing || state.isRefreshing,
            isBusy = operationsBusy,
            onBack = navigator::back,
            onOpenPanel = { navigator.open(WearRoute.Operations(WearOperationsPage.SuSFS)) },
            hasOperationsPanel = true,
            panelLabel = stringResource(WearR.string.wear_operations),
        ) { spec ->
            item { WearPageHeader(spec, stringResource(R.string.susfs_tab_status)) }
            if (config?.enabled == false) {
                item {
                    WearRefreshItem(
                        spec,
                        Modifier.padding(bottom = WearSuSFSWarningBottomPadding)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    ) {
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(WearR.string.wear_susfs_disabled_title),
                            disabledNotice::show,
                            icon = Icons.Rounded.Warning,
                            description = stringResource(WearR.string.wear_tap_to_view),
                            transformed = false,
                            transformSurface = true,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer,
                                iconColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        )
                    }
                }
            }
            item {
                WearSettingsSwitchWidget(
                    spec,
                    stringResource(R.string.susfs_enable_config),
                    config?.enabled == true,
                    { enabled -> submit({ SuSFSUiAction.SetEnabled(enabled, it) }) },
                    enabled = config != null && !operationsBusy,
                    icon = Icons.Rounded.VisibilityOff,
                    secondaryLabel = stringResource(R.string.susfs_enable_config_summary),
                )
            }
            item {
                WearInfoCard(spec) {
                    WearInfoRow(
                        icon = Icons.Rounded.Info,
                        label = stringResource(R.string.susfs_status_version),
                        value = state.statusInfo?.version?.ifBlank { noData } ?: noData,
                    )
                }
            }
            item {
                WearInfoCard(spec) {
                    WearInfoRow(
                        icon = Icons.Rounded.Tune,
                        label = stringResource(R.string.susfs_status_variant),
                        value = state.statusInfo?.variant?.ifBlank { noData } ?: noData,
                    )
                }
            }
            item { WearSettingsJumpPageWidget(spec, stringResource(R.string.susfs_status_enabled_features), { navigator.open(WearRoute.SuSFSCapabilities) }, icon = Icons.Rounded.Info) }
        }
    }
    WearSubNavigation(
        navigator,
        operationsFor = { route ->
            when (route) {
                is WearRoute.SuSFSAdd, is WearRoute.SuSFSUidFilter -> null
                WearRoute.SuSFSSection(WearSuSFSSection.Standard.name) -> null
                else -> route.suSFSOperations()
            }
        },
        operationsContent = { operations, close, closing ->
            WearOperationsPanel(
                page = operations.page,
                susfsSection = operations.susfsSection,
                onBack = close,
                onClosing = closing,
                onOpen = navigator::open,
                isBusy = operationsBusy,
                isRefreshing = refreshing || state.isRefreshing,
                onRefresh = when (operations.page) {
                    WearOperationsPage.SuSFS, WearOperationsPage.SuSFSSection -> {
                        { scope.launch { refresh() } }
                    }

                    else -> null
                },
                onExportConfig = { launchPicker(true) },
                onImportConfig = { launchPicker(false) },
                onRestoreConfig = restore::show,
            )
        },
    ) { route ->
        when (route) {
            WearRoute.SuSFSStatus -> statusContent()

            WearRoute.SuSFSCapabilities -> WearList(onBack = navigator::back) { spec ->
                item { WearPageHeader(spec, stringResource(R.string.susfs_status_enabled_features)) }
                val features = state.statusInfo?.enabledFeatures.orEmpty().lines().filter(String::isNotBlank)
                if (features.isEmpty()) {
                    item { WearEmptyState(spec, Icons.Rounded.Info, noData) }
                }
                LazySegmentedColumn(features.withIndex().toList(), { it.index }) { feature ->
                    WearInfoCard(spec) { WearInfoRow(Icons.Rounded.Info, feature.value, stringResource(WearR.string.wear_enabled)) }
                }
            }

            is WearRoute.SuSFSSection -> if (config != null && config.enabled) {
                val section = WearSuSFSSection.valueOf(route.section)
                if (section == WearSuSFSSection.Standard) {
                    WearSuSFSStandardPage(
                        config,
                        operationsBusy,
                        viewModel,
                        navigator::back,
                        isRefreshing = refreshing || state.isRefreshing,
                        onRefresh = { scope.launch { refresh() } },
                    ) { command, onSuccess -> submit(command, onSuccess = onSuccess) }
                } else {
                    WearSuSFSEntriesPage(
                        section,
                        config,
                        busy,
                        navigator::back,
                        onOpenPanel = { navigator.open(WearRoute.Operations(WearOperationsPage.SuSFSSection, route.section)) },
                        isRefreshing = refreshing || state.isRefreshing,
                        onSelect = { navigator.open(WearRoute.SuSFSDetail(route.section, it)) },
                    )
                }
            }

            is WearRoute.SuSFSAdd -> WearSuSFSAddPage(WearSuSFSSection.valueOf(route.section), operationsBusy, navigator::back, ::addEntries)

            is WearRoute.SuSFSUidFilter -> if (config != null) {
                WearSuSFSUidFilterPage(WearSuSFSUidFilter.valueOf(route.filter), config, viewModel, operationsBusy, navigator::back) { command, session ->
                    submit(command) {
                        if (navigator.top === route) session.close(navigator::back)
                    }
                }
            }

            is WearRoute.SuSFSDetail -> if (config != null) {
                WearSuSFSDetailPage(WearSuSFSSection.valueOf(route.section), config, route.path, operationsBusy, navigator::back) { command ->
                    submit(command) { if (navigator.top == route) navigator.back() }
                }
            }

            else -> WearList(
                isLoading = state.isLoading || busy,
                isRefreshing = refreshing || state.isRefreshing,
                isBusy = operationsBusy,
                onBack = onBack,
                onOpenPanel = { navigator.open(WearRoute.Operations(WearOperationsPage.SuSFS)) },
                hasOperationsPanel = true,
                panelLabel = stringResource(WearR.string.wear_operations),
            ) { spec ->
                item { WearPageHeader(spec, stringResource(R.string.susfs_config_title)) }
                item { WearSettingsJumpPageWidget(spec, stringResource(R.string.susfs_tab_status), { navigator.open(WearRoute.SuSFSStatus) }, icon = Icons.Rounded.Info) }
                SegmentedColumn(WearSuSFSSection.entries, { it.name }) { entry ->
                    WearSettingsJumpPageWidget(spec, stringResource(entry.title), { navigator.open(WearRoute.SuSFSSection(entry.name)) }, icon = entry.icon, enabled = config?.enabled == true)
                }
                SegmentedColumn(WearSuSFSUidFilter.entries, { it.name }) { filter ->
                    WearSettingsJumpPageWidget(spec, stringResource(filter.info.title), { navigator.open(WearRoute.SuSFSUidFilter(filter.name)) }, icon = Icons.Rounded.Security, enabled = config?.enabled == true)
                }
            }
        }
    }
}
