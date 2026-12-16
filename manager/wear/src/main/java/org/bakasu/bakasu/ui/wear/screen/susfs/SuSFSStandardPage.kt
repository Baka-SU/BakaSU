package org.bakasu.bakasu.ui.wear.screen.susfs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.SuSFSConfig
import org.bakasu.bakasu.ui.viewmodel.SuSFSCommandReply
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SuSFSViewModel
import org.bakasu.bakasu.ui.viewmodel.awaitSuSFSSlotInfo
import org.bakasu.bakasu.ui.wear.OperationsPage
import org.bakasu.bakasu.ui.wear.OperationsPanel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.groupGap
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun SuSFSStandardPage(
    config: SuSFSConfig,
    busy: Boolean,
    viewModel: SuSFSViewModel,
    onBack: () -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onCommand: ((SuSFSCommandReply) -> SuSFSUiAction, () -> Unit) -> Unit,
) {
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.SuSFSSection(SuSFSSection.Standard.name))
    var release by rememberSaveable { mutableStateOf(config.uname.release) }
    var version by rememberSaveable { mutableStateOf(config.uname.version) }
    var cmdline by rememberSaveable { mutableStateOf(config.cmdline_or_bootconfig) }
    var slotLoading by remember { mutableStateOf(false) }
    var slotFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sortedSlots = remember(state.slotInfo, slotFailed) {
        state.slotInfo?.takeUnless { slotFailed }?.sortedBy { it.slotName }.orEmpty()
    }
    val unset = stringResource(R.string.susfs_standard_not_set)
    SubNavigation(
        navigator,
        operationsFor = { it.susfsOperations() },
        operationsContent = { operations, close, closing ->
            OperationsPanel(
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
        if (route == Route.SuSFSUname || route == Route.SuSFSSlots || route == Route.SuSFSCmdline) {
            val shownPage = when (route) {
                Route.SuSFSUname -> "uname"
                Route.SuSFSSlots -> "slots"
                else -> "cmdline"
            }
            val back = navigator::back
            val save: () -> Unit = {
                val command: (SuSFSCommandReply) -> SuSFSUiAction = when (shownPage) {
                    "uname" -> ({ SuSFSUiAction.SetUname(release.trim(), version.trim(), it) })
                    else -> ({ SuSFSUiAction.SetCmdlineOrBootconfig(cmdline.trim(), it) })
                }
                onCommand(command) { while (navigator.backStack.size > 1) navigator.back() }
            }
            ScreenList(
                isLoading = busy || slotLoading,
                onBack = back,
                confirmLabel = stringResource(AppR.string.wear_susfs_apply_save),
                confirmIcon = Icons.Rounded.Save,
                onConfirm = save.takeUnless { shownPage == "slots" },
            ) { spec ->
                item {
                    PageHeader(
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
                when (shownPage) {
                    "uname" -> {
                        lazySegmentedColumn(
                            listOf("release", "version"),
                            { it: String -> it },
                            { name ->
                                SettingsTextFieldWidget(
                                    spec,
                                    stringResource(
                                        if (name == "release") {
                                            R.string.susfs_standard_uname_release
                                        } else {
                                            R.string.susfs_standard_uname_version
                                        },
                                    ),
                                    if (name == "release") release else version,
                                    { if (name == "release") release = it else version = it },
                                    icon = if (name == "release") Icons.Rounded.Memory else Icons.Rounded.Info,
                                    placeholder = unset,
                                )
                            },
                        )
                        item {
                            SettingsJumpPageWidget(
                                spec,
                                stringResource(R.string.susfs_standard_uname_tab_slot_info),
                                {
                                    navigator.open(Route.SuSFSSlots)
                                    slotLoading = true
                                    slotFailed = false
                                    scope.launch {
                                        try {
                                            slotFailed = awaitSuSFSSlotInfo(viewModel) == null
                                        } finally {
                                            slotLoading = false
                                        }
                                    }
                                },
                                icon = Icons.Rounded.Storage,
                            )
                        }
                    }

                    "slots" -> {
                        if (slotFailed) {
                            item {
                                LoadFailureContent(
                                    spec,
                                    stringResource(R.string.susfs_standard_uname_slot_info_load_failed),
                                )
                            }
                        } else if (state.slotInfo?.isEmpty() == true) {
                            item {
                                EmptyState(
                                    spec,
                                    Icons.Rounded.Storage,
                                    stringResource(R.string.susfs_standard_uname_slot_info_empty),
                                )
                            }
                        }
                        lazySegmentedColumn(
                            sortedSlots,
                            { it.slotName },
                        ) { slot ->
                            SettingsJumpPageWidget(
                                spec,
                                slot.slotName,
                                {
                                    onCommand({
                                        SuSFSUiAction.SetUname(
                                            slot.uname.trim(),
                                            slot.buildTime.trim(),
                                            it,
                                        )
                                    }) { while (navigator.backStack.size > 1) navigator.back() }
                                },
                                icon = Icons.Rounded.Storage,
                                description = stringResource(AppR.string.wear_joined, slot.uname, slot.buildTime),
                            )
                        }
                    }

                    else -> {
                        item {
                            SettingsTextFieldWidget(
                                spec,
                                stringResource(R.string.susfs_standard_cmdline_path),
                                cmdline,
                                { cmdline = it },
                                icon = Icons.Rounded.Terminal,
                                placeholder = unset,
                            )
                        }
                    }
                }
            }
        } else {
            ScreenList(
                isLoading = busy,
                isRefreshing = isRefreshing,
                isBusy = busy,
                onBack = onBack,
                onOpenPanel = { navigator.open(Route.Operations(OperationsPage.SuSFSSection, SuSFSSection.Standard.name)) },
                hasOperationsPanel = true,
                panelLabel = stringResource(AppR.string.wear_operations),
            ) { spec ->
                item { PageHeader(spec, stringResource(R.string.susfs_tab_standard)) }
                item { SectionHeader(spec, stringResource(AppR.string.wear_susfs_logging_hiding)) }
                this@ScreenList.lazySegmentedColumn(
                    listOf(SuSFSDescription.Logging, SuSFSDescription.Avc, SuSFSDescription.Mounts),
                    { it: SuSFSDescription -> it.name },
                    { topic ->
                        SettingsSwitchWidget(
                            spec,
                            stringResource(topic.title),
                            when (topic) {
                                SuSFSDescription.Logging -> config.logging
                                SuSFSDescription.Avc -> config.avc_log_spoofing
                                else -> config.hide_sus_mnts_for_non_su_procs
                            },
                            { checked ->
                                onCommand({ reply ->
                                    when (topic) {
                                        SuSFSDescription.Logging -> SuSFSUiAction.EnableLog(
                                            checked,
                                            reply,
                                        )

                                        SuSFSDescription.Avc -> SuSFSUiAction.EnableAvcLogSpoofing(
                                            checked,
                                            reply,
                                        )

                                        else -> SuSFSUiAction.HideSusMnts(checked, reply)
                                    }
                                }, {})
                            },
                            icon = when (topic) {
                                SuSFSDescription.Logging -> Icons.AutoMirrored.Rounded.Article
                                SuSFSDescription.Avc -> Icons.Rounded.Policy
                                else -> Icons.Rounded.FolderOff
                            },
                            secondaryLabel = stringResource(topic.summary),
                        )
                    },
                )
                groupGap(SuSFSSection.Standard)
                item { SectionHeader(spec, stringResource(AppR.string.wear_system_information)) }
                item {
                    SettingsJumpPageWidget(spec, stringResource(R.string.susfs_standard_uname), {
                        release = config.uname.release
                        version = config.uname.version
                        navigator.open(Route.SuSFSUname)
                    }, icon = Icons.Rounded.Memory, description = stringResource(AppR.string.wear_joined, config.uname.release, config.uname.version))
                }
                item {
                    SettingsJumpPageWidget(spec, stringResource(R.string.susfs_standard_cmdline_or_bootconfig), {
                        cmdline = config.cmdline_or_bootconfig
                        navigator.open(Route.SuSFSCmdline)
                    }, icon = Icons.Rounded.Terminal, description = config.cmdline_or_bootconfig.ifBlank { unset })
                }
            }
        }
    }
}
