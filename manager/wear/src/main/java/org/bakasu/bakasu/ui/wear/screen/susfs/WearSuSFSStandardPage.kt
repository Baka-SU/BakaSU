package org.bakasu.bakasu.ui.wear.screen.susfs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.SuSFSConfig
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SuSFSViewModel
import org.bakasu.bakasu.ui.viewmodel.awaitSuSFSSlotInfo
import org.bakasu.bakasu.ui.wear.WearOperationsPage
import org.bakasu.bakasu.ui.wear.WearOperationsPanel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearFeedbackEffect
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.WearTextInputPage
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.wearGroupGap
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun WearSuSFSStandardPage(
    config: SuSFSConfig,
    busy: Boolean,
    viewModel: SuSFSViewModel,
    onBack: () -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onCommand: (WearSuSFSCommand, () -> Unit) -> Unit,
) {
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.SuSFSSection(WearSuSFSSection.Standard.name))
    var release by rememberSaveable { mutableStateOf(config.uname.release) }
    var version by rememberSaveable { mutableStateOf(config.uname.version) }
    var cmdline by rememberSaveable { mutableStateOf(config.cmdline_or_bootconfig) }
    var slotLoading by remember { mutableStateOf(false) }
    var slotFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    var feedback by remember { mutableStateOf<String?>(null) }
    WearFeedbackEffect(feedback) { feedback = null }
    val unset = stringResource(R.string.susfs_standard_not_set)
    WearSubNavigation(
        navigator,
        operationsFor = { it.suSFSOperations() },
        operationsContent = { operations, close, closing ->
            WearOperationsPanel(
                page = operations.page,
                susfsSection = operations.susfsSection,
                onBack = close,
                onClosing = closing,
                onOpen = navigator::open,
                isBusy = busy,
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
            )
        },
    ) { route ->
        if (route is WearRoute.SuSFSStandardField) {
            val shownField = route.field
            WearTextInputPage(
                stringResource(
                    when (shownField) {
                        "release" -> R.string.susfs_standard_uname_release
                        "version" -> R.string.susfs_standard_uname_version
                        else -> R.string.susfs_standard_cmdline_path
                    },
                ),
                when (shownField) {
                    "release" -> release
                    "version" -> version
                    else -> cmdline
                },
            ) {
                when (shownField) {
                    "release" -> release = it.trim()
                    "version" -> version = it.trim()
                    else -> cmdline = it.trim()
                }
                navigator.back()
            }
        } else if (route == WearRoute.SuSFSUname || route == WearRoute.SuSFSSlots || route == WearRoute.SuSFSCmdline) {
            val shownPage = when (route) {
                WearRoute.SuSFSUname -> "uname"
                WearRoute.SuSFSSlots -> "slots"
                else -> "cmdline"
            }
            val back = navigator::back
            WearList(
                isLoading = busy || slotLoading,
                onBack = back,
                confirmLabel = stringResource(WearR.string.wear_susfs_apply_save),
                confirmIcon = Icons.Rounded.Save,
                onConfirm = if (shownPage == "slots") {
                    null
                } else {
                    (
                        {
                            val error = if (shownPage == "cmdline") wearSuSFSCmdlineError(cmdline) else null
                            if (error != null) {
                                feedback = resources.getString(error, resources.getString(R.string.susfs_standard_cmdline_path))
                            }
                            if (error == null) {
                                val command: WearSuSFSCommand = if (shownPage == "uname") {
                                    ({ SuSFSUiAction.SetUname(release, version, it) })
                                } else {
                                    ({ SuSFSUiAction.SetCmdlineOrBootconfig(cmdline, it) })
                                }
                                onCommand(command) { while (navigator.backStack.size > 1) navigator.back() }
                            }
                        }
                        )
                },
            ) { spec ->
                item {
                    WearPageHeader(
                        spec,
                        stringResource(
                            when (shownPage) {
                                "uname" -> R.string.susfs_standard_uname
                                "slots" -> R.string.susfs_standard_uname_tab_slot_info
                                else -> R.string.susfs_standard_cmdline_or_bootconfig
                            },
                        ),
                    )
                }
                if (shownPage == "uname") {
                    SegmentedColumn(listOf("release", "version"), { it }) { name ->
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(
                                if (name == "release") {
                                    R.string.susfs_standard_uname_release
                                } else {
                                    R.string.susfs_standard_uname_version
                                },
                            ),
                            { navigator.open(WearRoute.SuSFSStandardField(name)) },
                            icon = if (name == "release") Icons.Rounded.Memory else Icons.Rounded.Info,
                            description = (if (name == "release") release else version).ifBlank { unset },
                        )
                    }
                    item {
                        WearSettingsJumpPageWidget(spec, stringResource(R.string.susfs_standard_uname_tab_slot_info), {
                            navigator.open(WearRoute.SuSFSSlots)
                            slotLoading = true
                            slotFailed = false
                            scope.launch {
                                try {
                                    slotFailed = awaitSuSFSSlotInfo(viewModel) == null
                                } finally {
                                    slotLoading = false
                                }
                            }
                        }, icon = Icons.Rounded.Storage)
                    }
                } else if (shownPage == "slots") {
                    if (slotFailed) {
                        item {
                            WearLoadFailureContent(spec, stringResource(R.string.susfs_standard_uname_slot_info_load_failed))
                        }
                    } else if (state.slotInfo?.isEmpty() == true) {
                        item {
                            WearEmptyState(spec, Icons.Rounded.Storage, stringResource(R.string.susfs_standard_uname_slot_info_empty))
                        }
                    }
                    LazySegmentedColumn(state.slotInfo?.takeUnless { slotFailed }?.sortedBy { it.slotName }.orEmpty(), { it.slotName }) { slot ->
                        WearSettingsJumpPageWidget(spec, slot.slotName, {
                            onCommand({ SuSFSUiAction.SetUname(slot.uname.trim(), slot.buildTime.trim(), it) }) { while (navigator.backStack.size > 1) navigator.back() }
                        }, icon = Icons.Rounded.Storage, description = stringResource(WearR.string.wear_joined, slot.uname, slot.buildTime))
                    }
                } else {
                    item {
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.susfs_standard_cmdline_path),
                            { navigator.open(WearRoute.SuSFSStandardField("cmdline")) },
                            icon = Icons.Rounded.Terminal,
                            description = cmdline.ifBlank { unset },
                        )
                    }
                }
            }
        } else {
            WearList(
                isLoading = busy,
                isRefreshing = isRefreshing,
                isBusy = busy,
                onBack = onBack,
                onOpenPanel = { navigator.open(WearRoute.Operations(WearOperationsPage.SuSFSSection, WearSuSFSSection.Standard.name)) },
                hasOperationsPanel = true,
                panelLabel = stringResource(WearR.string.wear_operations),
            ) { spec ->
                item { WearPageHeader(spec, stringResource(R.string.susfs_tab_standard)) }
                item { WearSectionHeader(spec, stringResource(WearR.string.wear_susfs_logging_hiding)) }
                SegmentedColumn(listOf(WearSuSFSDescription.Logging, WearSuSFSDescription.Avc, WearSuSFSDescription.Mounts), { it.name }) { topic ->
                    WearSettingsSwitchWidget(
                        spec,
                        stringResource(topic.title),
                        when (topic) {
                            WearSuSFSDescription.Logging -> config.logging
                            WearSuSFSDescription.Avc -> config.avc_log_spoofing
                            else -> config.hide_sus_mnts_for_non_su_procs
                        },
                        { checked ->
                            onCommand({ reply ->
                                when (topic) {
                                    WearSuSFSDescription.Logging -> SuSFSUiAction.EnableLog(checked, reply)
                                    WearSuSFSDescription.Avc -> SuSFSUiAction.EnableAvcLogSpoofing(checked, reply)
                                    else -> SuSFSUiAction.HideSusMnts(checked, reply)
                                }
                            }, {})
                        },
                        icon = when (topic) {
                            WearSuSFSDescription.Logging -> Icons.Rounded.Article
                            WearSuSFSDescription.Avc -> Icons.Rounded.Policy
                            else -> Icons.Rounded.FolderOff
                        },
                        secondaryLabel = stringResource(topic.summary),
                    )
                }
                wearGroupGap(WearSuSFSSection.Standard)
                item { WearSectionHeader(spec, stringResource(WearR.string.wear_system_information)) }
                item {
                    WearSettingsJumpPageWidget(spec, stringResource(R.string.susfs_standard_uname), {
                        release = config.uname.release
                        version = config.uname.version
                        navigator.open(WearRoute.SuSFSUname)
                    }, icon = Icons.Rounded.Memory, description = stringResource(WearR.string.wear_joined, config.uname.release, config.uname.version))
                }
                item {
                    WearSettingsJumpPageWidget(spec, stringResource(R.string.susfs_standard_cmdline_or_bootconfig), {
                        cmdline = config.cmdline_or_bootconfig
                        navigator.open(WearRoute.SuSFSCmdline)
                    }, icon = Icons.Rounded.Terminal, description = config.cmdline_or_bootconfig.ifBlank { unset })
                }
            }
        }
    }
}
