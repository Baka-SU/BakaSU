package org.bakasu.bakasu.ui.wear.screen.susfs

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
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
import org.bakasu.bakasu.ui.wear.OperationsPage
import org.bakasu.bakasu.ui.wear.OperationsPanel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.NoticeDialog
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.RefreshItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

enum class SuSFSSection(
    @StringRes val title: Int,
    val icon: ImageVector,
    @StringRes val addTitle: Int = title,
) {
    Standard(R.string.susfs_tab_standard, Icons.Rounded.Tune),
    Path(R.string.susfs_tab_sus_path, Icons.Rounded.Folder, AppR.string.wear_susfs_add_path),
    Kstat(R.string.susfs_tab_sus_kstat, Icons.Rounded.Storage, AppR.string.wear_susfs_add_kstat),
    Redirect(R.string.susfs_tab_open_redirect, Icons.AutoMirrored.Rounded.AltRoute, AppR.string.wear_susfs_add_redirect),
    Map(R.string.susfs_tab_sus_map, Icons.Rounded.Map, AppR.string.wear_susfs_add_map),
}

@Composable
fun SuSFSPage(onBack: () -> Unit) {
    val viewModel = koinViewModel<SuSFSViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.SuSFS)
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var pendingImport by rememberSaveable { mutableStateOf("") }
    val resources = LocalResources.current
    val failed = stringResource(AppR.string.wear_susfs_incomplete)
    val succeeded = stringResource(AppR.string.wear_susfs_applied)
    val noData = stringResource(R.string.susfs_status_no_data)
    val batchResult = stringResource(R.string.susfs_entry_import_success)
    val backupFileName = stringResource(AppR.string.wear_susfs_backup_file_name)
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

    fun submit(command: (SuSFSCommandReply) -> SuSFSUiAction, onSuccess: () -> Unit = {}) {
        if (busy) return
        busy = true
        result = null
        scope.launch {
            try {
                var feedbackResource = R.string.susfs_operation_failed
                var failureResource = AppR.string.wear_susfs_incomplete
                submitSuSFS(
                    execute = {
                        awaitSuSFSBoolean(viewModel) { reply ->
                            command(reply).also {
                                feedbackResource = it.feedbackResource(true)
                                failureResource = it.feedbackResource(false)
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

    fun addEntries(commands: List<(SuSFSCommandReply) -> SuSFSUiAction>) {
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
                    resources.getString(if (failCount > 0) AppR.string.wear_susfs_batch_incomplete else AppR.string.wear_susfs_batch_effect, batchResult.format(successCount, failCount))
                } else if (failCount == 0) {
                    succeeded
                } else {
                    failed
                }
                if (failCount == 0 && navigator.top is Route.SuSFSAdd) navigator.back()
            } finally {
                busy = false
            }
        }
    }

    FeedbackEffect(result) { result = null }
    ActivityResumeEffect(viewModel) { refresh() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { if (it is SuSFSUiEvent.Error) result = it.message.ifBlank { failed } }
    }
    LaunchedEffect(config?.enabled) {
        if (config?.enabled == false && navigator.backStack.any { it is Route.SuSFSSection }) {
            while (navigator.backStack.size > 1) navigator.back()
        }
    }
    val confirmImport = rememberConfirmDialog(
        stringResource(R.string.susfs_backup_import_confirm_title),
        stringResource(R.string.susfs_backup_import_confirm_message),
    ) {
        submit({ SuSFSUiAction.ImportConfig(pendingImport, it) })
    }
    val restore = rememberConfirmDialog(
        stringResource(R.string.susfs_backup_restore_default),
        stringResource(R.string.susfs_backup_restore_default_desc),
    ) {
        submit({ SuSFSUiAction.RestoreDefault(it) })
    }
    fun importSelected(uri: String) {
        pendingImport = uri
        confirmImport.show()
    }
    val exportLauncher = rememberDocumentLauncher(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) submit({ SuSFSUiAction.ExportConfig(uri.toString(), it) })
    }
    val importLauncher = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) importSelected(uri.toString())
    }

    fun launchPicker(export: Boolean) {
        runCatching {
            if (export) exportLauncher(backupFileName) else importLauncher(arrayOf("application/json"))
        }.onFailure { result = resources.getString(R.string.susfs_operation_failed) }
    }
    val statusContent: @Composable () -> Unit = {
        val disabledNotice = rememberCustomDialog { dismiss ->
            NoticeDialog(
                visible = true,
                onDismissRequest = dismiss,
                icon = { DialogIcon(Icons.Rounded.Warning) },
                title = { Text(stringResource(AppR.string.wear_susfs_disabled_title)) },
                text = { Text(stringResource(R.string.susfs_config_disable_warning)) },
                confirmLabel = stringResource(R.string.confirm),
            )
        }
        ScreenList(
            isLoading = state.isLoading || busy,
            isRefreshing = refreshing || state.isRefreshing,
            isBusy = operationsBusy,
            onBack = navigator::back,
            onOpenPanel = { navigator.open(Route.Operations(OperationsPage.SuSFS)) },
            hasOperationsPanel = true,
            panelLabel = stringResource(AppR.string.wear_operations),
        ) { spec ->
            item { PageHeader(spec, stringResource(R.string.susfs_tab_status)) }
            if (config?.enabled == false) {
                item {
                    RefreshItem(
                        spec,
                        Modifier.padding(bottom = 8.dp)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    ) {
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(AppR.string.wear_susfs_disabled_title),
                            disabledNotice::show,
                            icon = Icons.Rounded.Warning,
                            description = stringResource(AppR.string.wear_tap_to_view),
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
                SettingsSwitchWidget(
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
                InfoCard(spec) {
                    InfoRow(
                        icon = Icons.Rounded.Info,
                        label = stringResource(R.string.susfs_status_version),
                        value = state.statusInfo?.version?.ifBlank { noData } ?: noData,
                    )
                }
            }
            item {
                InfoCard(spec) {
                    InfoRow(
                        icon = Icons.Rounded.Tune,
                        label = stringResource(R.string.susfs_status_variant),
                        value = state.statusInfo?.variant?.ifBlank { noData } ?: noData,
                    )
                }
            }
            item { SettingsJumpPageWidget(spec, stringResource(R.string.susfs_status_enabled_features), { navigator.open(Route.SuSFSCapabilities) }, icon = Icons.Rounded.Info) }
        }
    }
    SubNavigation(
        navigator,
        operationsFor = { route ->
            when (route) {
                is Route.SuSFSAdd, is Route.SuSFSUidFilter -> null
                Route.SuSFSSection(SuSFSSection.Standard.name) -> null
                else -> route.susfsOperations()
            }
        },
        operationsContent = { operations, close, closing ->
            OperationsPanel(
                page = operations.page,
                susfsSection = operations.susfsSection,
                onBack = close,
                onClosing = closing,
                onOpen = navigator::open,
                isBusy = operationsBusy,
                isRefreshing = refreshing || state.isRefreshing,
                onRefresh = when (operations.page) {
                    OperationsPage.SuSFS, OperationsPage.SuSFSSection -> {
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
            Route.SuSFSStatus -> statusContent()

            Route.SuSFSCapabilities -> ScreenList(onBack = navigator::back) { spec ->
                item { PageHeader(spec, stringResource(R.string.susfs_status_enabled_features)) }
                val features = state.statusInfo?.enabledFeatures.orEmpty().lines().filter(String::isNotBlank)
                if (features.isEmpty()) {
                    item { EmptyState(spec, Icons.Rounded.Info, noData) }
                }
                lazySegmentedColumn(features.withIndex().toList(), { it.index }) { feature ->
                    InfoCard(spec) { InfoRow(Icons.Rounded.Info, feature.value, stringResource(AppR.string.wear_enabled)) }
                }
            }

            is Route.SuSFSSection -> if (config != null && config.enabled) {
                val section = SuSFSSection.valueOf(route.section)
                if (section == SuSFSSection.Standard) {
                    SuSFSStandardPage(
                        config,
                        operationsBusy,
                        viewModel,
                        navigator::back,
                        isRefreshing = refreshing || state.isRefreshing,
                        onRefresh = { scope.launch { refresh() } },
                    ) { command, onSuccess -> submit(command, onSuccess = onSuccess) }
                } else {
                    SuSFSEntriesPage(
                        section,
                        config,
                        busy,
                        navigator::back,
                        onOpenPanel = { navigator.open(Route.Operations(OperationsPage.SuSFSSection, route.section)) },
                        isRefreshing = refreshing || state.isRefreshing,
                        onSelect = { navigator.open(Route.SuSFSDetail(route.section, it)) },
                    )
                }
            }

            is Route.SuSFSAdd -> SuSFSAddPage(SuSFSSection.valueOf(route.section), operationsBusy, navigator::back, ::addEntries)

            is Route.SuSFSUidFilter -> if (config != null) {
                SuSFSUidFilterPage(SuSFSUidFilter.valueOf(route.filter), config, viewModel, operationsBusy, navigator::back) { command, session ->
                    submit(command) {
                        if (navigator.top === route) session.close(navigator::back)
                    }
                }
            }

            is Route.SuSFSDetail -> if (config != null) {
                SuSFSDetailPage(SuSFSSection.valueOf(route.section), config, route.path, operationsBusy, navigator::back) { command ->
                    submit(command) { if (navigator.top == route) navigator.back() }
                }
            }

            else -> ScreenList(
                isLoading = state.isLoading || busy,
                isRefreshing = refreshing || state.isRefreshing,
                isBusy = operationsBusy,
                onBack = onBack,
                onOpenPanel = { navigator.open(Route.Operations(OperationsPage.SuSFS)) },
                hasOperationsPanel = true,
                panelLabel = stringResource(AppR.string.wear_operations),
            ) { spec ->
                item { PageHeader(spec, stringResource(R.string.susfs_config_title)) }
                item { SettingsJumpPageWidget(spec, stringResource(R.string.susfs_tab_status), { navigator.open(Route.SuSFSStatus) }, icon = Icons.Rounded.Info) }
                lazySegmentedColumn(
                    SuSFSSection.entries,
                    { it: SuSFSSection -> it.name },
                    { entry ->
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(entry.title),
                            { navigator.open(Route.SuSFSSection(entry.name)) },
                            icon = entry.icon,
                            enabled = config?.enabled == true,
                        )
                    },
                )
                lazySegmentedColumn(
                    SuSFSUidFilter.entries,
                    { it: SuSFSUidFilter -> it.name },
                    { filter ->
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(filter.info.title),
                            { navigator.open(Route.SuSFSUidFilter(filter.name)) },
                            icon = Icons.Rounded.Security,
                            enabled = config?.enabled == true,
                        )
                    },
                )
            }
        }
    }
}
