package org.bakasu.bakasu.ui.wear

import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Article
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
import androidx.compose.material.icons.rounded.Sort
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
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.viewmodel.SortType
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiAction
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiState
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearIconAction
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.screen.susfs.WearSuSFSPanelAction
import org.bakasu.bakasu.ui.wear.screen.susfs.suSFSPanelActions
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun WearOperationsPanel(
    page: WearOperationsPage,
    onBack: () -> Unit,
    onOpen: (WearRoute) -> Unit,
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
    onExportTemplates: () -> Unit = {},
    susfsSection: String = "",
    isBusy: Boolean = false,
    onExportConfig: () -> Unit = {},
    onImportConfig: () -> Unit = {},
    onRestoreConfig: () -> Unit = {},
    onImportEntries: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
) {
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val rebootMethods = wearRebootMethods()
    val moduleRepoLabel = stringResource(R.string.module_repo)
    val importEntriesAction = WearIconAction(Icons.Rounded.FileOpen, stringResource(R.string.susfs_entry_import_from_file), onImportEntries)
    val closeBeforeAction = page in listOf(WearOperationsPage.SuSFS, WearOperationsPage.SuSFSSection, WearOperationsPage.SuSFSAdd, WearOperationsPage.SuSFSUidFilter)
    val refreshAction = onRefresh?.let {
        WearIconAction(Icons.Rounded.Refresh, stringResource(WearR.string.wear_refresh), it, enabled = !isRefreshing)
    }
    val actions = when (page) {
        WearOperationsPage.SuSFS -> listOf(
            WearIconAction(Icons.Rounded.Save, stringResource(R.string.susfs_backup_export), onExportConfig),
            WearIconAction(Icons.Rounded.History, stringResource(R.string.susfs_backup_import), onImportConfig),
            WearIconAction(Icons.Rounded.History, stringResource(R.string.susfs_backup_restore_default), onRestoreConfig),
        )

        WearOperationsPage.SuSFSSection, WearOperationsPage.SuSFSAdd, WearOperationsPage.SuSFSUidFilter ->
            WearRoute.Operations(page, susfsSection).suSFSPanelActions(canRetryUidLoad = onRetry != null).mapNotNull { action ->
                when (action) {
                    WearSuSFSPanelAction.Add -> WearIconAction(Icons.Rounded.Add, stringResource(R.string.susfs_entry_manual_add), { onOpen(WearRoute.SuSFSAdd(susfsSection)) })
                    WearSuSFSPanelAction.Import -> importEntriesAction
                    WearSuSFSPanelAction.Retry -> onRetry?.let { WearIconAction(Icons.Rounded.Refresh, stringResource(WearR.string.wear_retry), it) }
                    WearSuSFSPanelAction.Refresh -> refreshAction
                }
            }

        WearOperationsPage.Home -> buildList {
            if (fullFeatured && susfsAvailable) {
                add(WearIconAction(Icons.Rounded.VisibilityOff, stringResource(R.string.susfs_config_setting_title), { onOpen(WearRoute.SuSFS) }))
            }
            if (rootAvailable) {
                if (susfsAvailable) {
                    add(WearIconAction(Icons.Rounded.RestartAlt, stringResource(R.string.reboot), { onOpen(WearRoute.Reboot) }))
                } else {
                    rebootMethods.forEach { (label, reason) ->
                        add(WearIconAction(Icons.Rounded.RestartAlt, stringResource(label), { onReboot(reason) }))
                    }
                }
            }
        }

        WearOperationsPage.SuperUser -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(R.string.search_apps), onSearch),
            WearIconAction(Icons.Rounded.Article, stringResource(R.string.sulog), { onOpen(WearRoute.Logs) }),
            WearIconAction(Icons.Rounded.Backup, stringResource(WearR.string.wear_allowlist_backup), { onOpen(WearRoute.AllowlistBackup) }),
            WearIconAction(Icons.Rounded.FilterList, stringResource(WearR.string.wear_filter_sort), { onOpen(WearRoute.AppFilter) }),
        )

        WearOperationsPage.Modules -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(R.string.search_modules), onSearch),
            WearIconAction(Icons.Rounded.Add, stringResource(R.string.install), onInstall),
            WearIconAction(
                Icons.Rounded.Cloud,
                moduleRepoLabel,
                { onOpen(WearRoute.ModuleRepo) },
            ),
            WearIconAction(Icons.Rounded.Sort, stringResource(WearR.string.wear_sort), { onOpen(WearRoute.ModuleSort) }),
        )

        WearOperationsPage.Logs -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(R.string.sulog_search_placeholder), onSearch),
            WearIconAction(Icons.Rounded.FilterList, stringResource(R.string.sulog_filter_title), { onOpen(WearRoute.LogOptions) }),
        )

        WearOperationsPage.Umount -> listOf(
            WearIconAction(Icons.Rounded.Add, stringResource(R.string.add_umount_path), { onOpen(WearRoute.AddUmount) }),
            WearIconAction(Icons.Rounded.Search, stringResource(WearR.string.wear_search_umount_paths), onSearch),
        )

        WearOperationsPage.DynamicManagerApps -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(R.string.search_apps), onSearch),
        )

        WearOperationsPage.TemplateChoice -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(WearR.string.wear_template_search), onSearch),
            WearIconAction(Icons.Rounded.Edit, stringResource(R.string.manage_app_profile), { onOpen(WearRoute.Templates) }),
        )

        WearOperationsPage.Templates -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(WearR.string.wear_template_search), onSearch),
            WearIconAction(Icons.Rounded.Add, stringResource(R.string.app_profile_template_create), { onOpen(WearRoute.TemplateEditor("", false, true)) }),
            WearIconAction(Icons.Rounded.ContentPaste, stringResource(R.string.app_profile_import_from_clipboard), onImportTemplates),
            WearIconAction(Icons.Rounded.ContentCopy, stringResource(R.string.app_profile_export_to_clipboard), onExportTemplates),
        )

        WearOperationsPage.Repository -> listOf(
            WearIconAction(Icons.Rounded.Search, stringResource(R.string.search_modules), onSearch),
            WearIconAction(Icons.Rounded.Sort, stringResource(WearR.string.wear_sort), { onOpen(WearRoute.ModuleRepoSort) }),
            WearIconAction(Icons.Rounded.Download, stringResource(WearR.string.wear_downloads), { onOpen(WearRoute.Downloads) }),
            WearIconAction(Icons.Rounded.Cloud, stringResource(R.string.repo_manage), { onOpen(WearRoute.RepositorySources) }),
        )
    }
    val menuActions = when (page) {
        WearOperationsPage.SuSFSSection, WearOperationsPage.SuSFSAdd, WearOperationsPage.SuSFSUidFilter -> actions
        else -> actions + listOfNotNull(refreshAction)
    }
    // Start the reveal at the end on its first layout, before the preview is shown.
    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = menuActions.lastIndex.coerceAtLeast(0))
    WearList(onClosePanel = {
        onBack()
        pendingAction?.invoke()
    }, onPanelClosing = onClosing, closePanelRequested = pendingAction != null, listState = listState) { spec ->
        LazySegmentedColumn(menuActions, { it.label }) { action ->
            WearSettingsJumpPageWidget(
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
                        { WearAutoMarqueeText(stringResource(R.string.susfs_entry_import_hint), maxLines = 1) }
                    }

                    else -> null
                },
            )
        }
    }
}

@Composable
internal fun WearSuperUserPanel(state: SuperUserUiState, onBack: () -> Unit, onAction: (SuperUserUiAction) -> Unit) {
    val listState = rememberPanelListState()
    WearList(onBack = onBack, listState = listState) { spec ->
        item { WearPageHeader(spec, stringResource(WearR.string.wear_filter_sort)) }
        item {
            WearSettingsSwitchWidget(
                spec,
                stringResource(R.string.show_system_apps),
                state.showSystemApps,
                { onAction(SuperUserUiAction.SetShowSystemApps(it)) },
                icon = Icons.Rounded.Android,
            )
        }
        LazySegmentedColumn(SortType.entries, { it }) { sort ->
            RadioButton(
                selected = sort == state.currentSortType,
                onSelect = { onAction(SuperUserUiAction.SetSort(sort)) },
                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
                icon = { Icon(Icons.Rounded.Sort, contentDescription = null) },
                label = { WearAutoMarqueeText(stringResource(sort.displayNameRes)) },
            )
        }
        item {
            WearSettingsSwitchWidget(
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
internal fun WearModulePanel(state: ModuleUiState, onBack: () -> Unit, onAction: (ModuleUiAction) -> Unit) {
    val listState = rememberPanelListState()
    WearList(onBack = onBack, listState = listState) { spec ->
        item { WearPageHeader(spec, stringResource(WearR.string.wear_sort)) }
        item {
            WearSettingsSwitchWidget(
                spec,
                stringResource(R.string.module_sort_action_first),
                state.sortActionFirst,
                { onAction(ModuleUiAction.Sort(state.sortEnabledFirst, it)) },
                icon = Icons.Rounded.Bolt,
            )
        }
        item {
            WearSettingsSwitchWidget(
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
internal fun WearRebootPanel(rootAvailable: Boolean, onBack: () -> Unit, onReboot: (String) -> Unit) {
    val listState = rememberPanelListState()
    val methods = wearRebootMethods()
    WearList(onBack = onBack, onClosePanel = onBack, listState = listState) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.reboot)) }
        methods.forEach { (label, reason) ->
            item {
                WearActionButton(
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
private fun wearRebootMethods(): Map<Int, String> {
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
