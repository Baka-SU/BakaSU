package org.bakasu.bakasu.ui.wear

import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerUiAction
import org.bakasu.bakasu.ui.viewmodel.DynamicManagerViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.viewmodel.SortType
import org.bakasu.bakasu.ui.viewmodel.SulogLoading
import org.bakasu.bakasu.ui.viewmodel.SulogUiAction
import org.bakasu.bakasu.ui.viewmodel.SulogViewModel
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiAction
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiState
import org.bakasu.bakasu.ui.viewmodel.SuperUserViewModel
import org.bakasu.bakasu.ui.viewmodel.TemplateUiAction
import org.bakasu.bakasu.ui.viewmodel.TemplateViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerScreenViewModel
import org.bakasu.bakasu.ui.viewmodel.UmountManagerUiAction
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.screen.susfs.SuSFSPanelAction
import org.bakasu.bakasu.ui.wear.screen.susfs.susfsPanelActions
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun OperationsPanel(
    page: OperationsPage,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    onSearch: () -> Unit = {},
    onInstall: () -> Unit = {},
    rootAvailable: Boolean = false,
    fullFeatured: Boolean = false,
    susfsAvailable: Boolean = false,
    onReboot: (String) -> Unit = {},
    onClosing: () -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    onImportTemplates: () -> Unit = {},
    onClearLogError: () -> Unit = {},
    susfsSection: String = "",
    isBusy: Boolean = false,
    onExportConfig: () -> Unit = {},
    onImportConfig: () -> Unit = {},
    onRestoreConfig: () -> Unit = {},
    onImportEntries: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
) {
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val rebootMethods = availableRebootMethods()
    val moduleRepoLabel = stringResource(R.string.module_repo)
    val importEntriesAction = IconAction(Icons.Rounded.FileOpen, stringResource(R.string.susfs_entry_import_from_file), onImportEntries)
    val closeBeforeAction = page in listOf(OperationsPage.SuSFS, OperationsPage.SuSFSSection, OperationsPage.SuSFSAdd, OperationsPage.SuSFSUidFilter)
    val refreshLabel = stringResource(AppR.string.wear_refresh)
    fun refresh(busy: Boolean, action: () -> Unit) = IconAction(Icons.Rounded.Refresh, refreshLabel, action, enabled = !busy)
    val refreshAction = when (page) {
        OperationsPage.SuperUser -> {
            val viewModel = koinActivityViewModel<SuperUserViewModel>()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            refresh(state.isRefreshing) { viewModel.dispatch(SuperUserUiAction.Refresh) }
        }

        OperationsPage.Modules -> {
            val viewModel = koinActivityViewModel<ModuleViewModel>()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            refresh(state.isRefreshing) { viewModel.dispatch(ModuleUiAction.Refresh(manual = true)) }
        }

        OperationsPage.Logs -> {
            val viewModel = koinActivityViewModel<SulogViewModel>()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val loading by viewModel.loading.collectAsStateWithLifecycle()
            refresh(loading != SulogLoading.NONE || state.isLoading || state.isRefreshing || state.isEnabling) {
                onClearLogError()
                viewModel.dispatch(SulogUiAction.Refresh)
            }
        }

        OperationsPage.Repository -> {
            val viewModel = koinActivityViewModel<ModuleRepoViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()
            refresh(isRefreshing || state.isRefreshing) { viewModel.refresh(fromPull = true) }
        }

        OperationsPage.Umount -> {
            val viewModel = koinActivityViewModel<UmountManagerScreenViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()
            refresh(state.isLoading || state.isRefreshing) { viewModel.dispatch(UmountManagerUiAction.Refresh()) }
        }

        OperationsPage.DynamicManagerApps -> {
            val viewModel = koinActivityViewModel<DynamicManagerViewModel>()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            refresh(state.isLoading || state.isRefreshing || state.isSubmitting) { viewModel.dispatch(DynamicManagerUiAction.Refresh) }
        }

        else -> onRefresh?.let { refresh(isRefreshing, it) }
    }
    val actions = when (page) {
        OperationsPage.SuSFS -> listOf(
            IconAction(Icons.Rounded.Save, stringResource(R.string.susfs_backup_export), onExportConfig),
            IconAction(Icons.Rounded.History, stringResource(R.string.susfs_backup_import), onImportConfig),
            IconAction(Icons.Rounded.History, stringResource(R.string.susfs_backup_restore_default), onRestoreConfig),
        )

        OperationsPage.SuSFSSection, OperationsPage.SuSFSAdd, OperationsPage.SuSFSUidFilter ->
            Route.Operations(page, susfsSection).susfsPanelActions(canRetryUidLoad = onRetry != null).mapNotNull { action ->
                when (action) {
                    SuSFSPanelAction.Add -> IconAction(Icons.Rounded.Add, stringResource(R.string.susfs_entry_manual_add)) {
                        onOpen(
                            Route.SuSFSAdd(susfsSection),
                        )
                    }

                    SuSFSPanelAction.Import -> importEntriesAction

                    SuSFSPanelAction.Retry -> onRetry?.let { IconAction(Icons.Rounded.Refresh, stringResource(AppR.string.wear_retry), it) }

                    SuSFSPanelAction.Refresh -> refreshAction
                }
            }

        OperationsPage.Home -> buildList {
            if (fullFeatured && susfsAvailable) {
                add(IconAction(Icons.Rounded.VisibilityOff, stringResource(R.string.susfs_config_setting_title), { onOpen(Route.SuSFS) }))
            }
            if (rootAvailable) {
                if (susfsAvailable) {
                    add(IconAction(Icons.Rounded.RestartAlt, stringResource(R.string.reboot), { onOpen(Route.Reboot) }))
                } else {
                    rebootMethods.forEach { (label, reason) ->
                        add(IconAction(Icons.Rounded.RestartAlt, stringResource(label), { onReboot(reason) }))
                    }
                }
            }
        }

        OperationsPage.SuperUser -> listOf(
            IconAction(Icons.Rounded.Search, stringResource(R.string.search_apps), onSearch),
            IconAction(Icons.AutoMirrored.Rounded.Article, stringResource(R.string.sulog), { onOpen(Route.Logs) }),
            IconAction(Icons.Rounded.Backup, stringResource(AppR.string.wear_allowlist_backup), { onOpen(Route.AllowlistBackup) }),
            IconAction(Icons.Rounded.FilterList, stringResource(AppR.string.wear_filter_sort), { onOpen(Route.AppFilter) }),
        )

        OperationsPage.Modules -> listOf(
            IconAction(Icons.Rounded.Search, stringResource(R.string.search_modules), onSearch),
            IconAction(Icons.Rounded.Add, stringResource(R.string.install), onInstall),
            IconAction(
                Icons.Rounded.Cloud,
                moduleRepoLabel,
                { onOpen(Route.ModuleRepo) },
            ),
            IconAction(Icons.AutoMirrored.Rounded.Sort, stringResource(AppR.string.wear_sort), { onOpen(Route.ModuleSort) }),
        )

        OperationsPage.Logs -> listOf(
            IconAction(Icons.Rounded.Search, stringResource(R.string.sulog_search_placeholder), onSearch),
            IconAction(Icons.Rounded.FilterList, stringResource(R.string.sulog_filter_title), { onOpen(Route.LogOptions) }),
        )

        OperationsPage.Umount -> listOf(
            IconAction(Icons.Rounded.Add, stringResource(R.string.add_umount_path), { onOpen(Route.AddUmount) }),
            IconAction(Icons.Rounded.Search, stringResource(AppR.string.wear_search_umount_paths), onSearch),
        )

        OperationsPage.DynamicManagerApps -> listOf(
            IconAction(Icons.Rounded.Search, stringResource(R.string.search_apps), onSearch),
        )

        OperationsPage.TemplateChoice -> listOf(
            IconAction(Icons.Rounded.Search, stringResource(AppR.string.wear_template_search), onSearch),
            IconAction(Icons.Rounded.Edit, stringResource(R.string.manage_app_profile), { onOpen(Route.Templates) }),
        )

        OperationsPage.Templates -> {
            val viewModel = koinActivityViewModel<TemplateViewModel>()
            listOf(
                IconAction(Icons.Rounded.Search, stringResource(AppR.string.wear_template_search), onSearch),
                IconAction(Icons.Rounded.Add, stringResource(R.string.app_profile_template_create), { onOpen(Route.TemplateEditor("", false, true)) }),
                IconAction(Icons.Rounded.ContentPaste, stringResource(R.string.app_profile_import_from_clipboard), onImportTemplates),
                IconAction(Icons.Rounded.ContentCopy, stringResource(R.string.app_profile_export_to_clipboard), { viewModel.dispatch(TemplateUiAction.Export) }),
            )
        }

        OperationsPage.Repository -> listOf(
            IconAction(Icons.Rounded.Search, stringResource(R.string.search_modules), onSearch),
            IconAction(Icons.AutoMirrored.Rounded.Sort, stringResource(AppR.string.wear_sort), { onOpen(Route.ModuleRepoSort) }),
            IconAction(Icons.Rounded.Download, stringResource(AppR.string.wear_downloads), { onOpen(Route.Downloads) }),
            IconAction(Icons.Rounded.Cloud, stringResource(R.string.repo_manage), { onOpen(Route.RepositorySources) }),
        )
    }
    val menuActions = when (page) {
        OperationsPage.SuSFSSection, OperationsPage.SuSFSAdd, OperationsPage.SuSFSUidFilter -> actions
        else -> actions + listOfNotNull(refreshAction)
    }
    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = menuActions.lastIndex.coerceAtLeast(0))
    ScreenList(onClosePanel = {
        onBack()
        pendingAction?.invoke()
    }, onPanelClosing = onClosing, closePanelRequested = pendingAction != null, listState = listState) { spec ->
        lazySegmentedColumn(menuActions, { it.label }) { action ->
            SettingsJumpPageWidget(
                spec,
                action.label,
                {
                    when {
                        closeBeforeAction || action == refreshAction -> pendingAction = action.onClick
                        else -> action.onClick()
                    }
                },
                icon = action.icon,
                enabled = action.enabled && !isBusy && pendingAction == null,
                secondaryLabelContent = when (action) {
                    importEntriesAction -> {
                        { AutoMarqueeText(stringResource(R.string.susfs_entry_import_hint), maxLines = 1) }
                    }

                    else -> null
                },
            )
        }
    }
}

@Composable
fun SuperUserPanel(state: SuperUserUiState, onBack: () -> Unit, onAction: (SuperUserUiAction) -> Unit) {
    val listState = rememberPanelListState()
    ScreenList(onBack = onBack, listState = listState) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_filter_sort)) }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(R.string.show_system_apps),
                state.showSystemApps,
                { onAction(SuperUserUiAction.SetShowSystemApps(it)) },
                icon = Icons.Rounded.Android,
            )
        }
        lazySegmentedColumn(SortType.entries, { it }) { sort ->
            RadioButton(
                selected = sort == state.currentSortType,
                onSelect = { onAction(SuperUserUiAction.SetSort(sort)) },
                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
                icon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null) },
                label = { AutoMarqueeText(stringResource(sort.displayNameRes)) },
            )
        }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(R.string.reverse_order),
                state.reverseOrder,
                { onAction(SuperUserUiAction.SetReverseOrder(it)) },
                icon = Icons.Rounded.SwapVert,
            )
        }
    }
}

@Composable
fun ModulePanel(state: ModuleUiState, onBack: () -> Unit, onAction: (ModuleUiAction) -> Unit) {
    val listState = rememberPanelListState()
    ScreenList(onBack = onBack, listState = listState) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_sort)) }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(R.string.module_sort_action_first),
                state.sortActionFirst,
                { onAction(ModuleUiAction.Sort(state.sortEnabledFirst, it)) },
                icon = Icons.Rounded.Bolt,
            )
        }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(R.string.module_sort_enabled_first),
                state.sortEnabledFirst,
                { onAction(ModuleUiAction.Sort(it, state.sortActionFirst)) },
                icon = Icons.Rounded.CheckCircle,
            )
        }
    }
}

@Composable
fun RebootPanel(rootAvailable: Boolean, onBack: () -> Unit, onReboot: (String) -> Unit) {
    val listState = rememberPanelListState()
    val methods = availableRebootMethods()
    ScreenList(onBack = onBack, onClosePanel = onBack, listState = listState) { spec ->
        item { PageHeader(spec, stringResource(R.string.reboot)) }
        methods.forEach { (label, reason) ->
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.RestartAlt,
                    stringResource(label),
                    { onReboot(reason) },
                    rootAvailable,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
    }
}

@Composable
private fun availableRebootMethods(): Map<Int, String> {
    val context = LocalContext.current
    val methods = linkedMapOf(
        R.string.reboot to "",
        R.string.reboot_soft to "soft_reboot",
        R.string.reboot_recovery to "recovery",
        R.string.reboot_bootloader to "bootloader",
        R.string.reboot_download to "download",
        R.string.reboot_edl to "edl",
    )
    @Suppress("DEPRECATION")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        context.getSystemService(PowerManager::class.java)?.isRebootingUserspaceSupported == true
    ) {
        methods[R.string.reboot_userspace] = "userspace"
    }
    return methods
}

@Composable
private fun rememberPanelListState(): androidx.wear.compose.foundation.lazy.TransformingLazyColumnState = rememberTransformingLazyColumnState()
