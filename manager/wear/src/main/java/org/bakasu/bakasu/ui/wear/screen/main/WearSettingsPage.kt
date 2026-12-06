package org.bakasu.bakasu.ui.wear.screen.main

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adb
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fence
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.KernelStatus
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.viewmodel.WearPreferences
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.WearSelection
import org.bakasu.bakasu.ui.wear.WearSettingsCategory
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.wearGroupGap
import org.bakasu.bakasu.ui.wear.screen.module.linkModeLabel
import org.bakasu.bakasu.ui.wear.screen.module.pickerModeLabel
import org.bakasu.bakasu.ui.wear.screen.module.suCompatModeLabel
import org.bakasu.bakasu.ui.wear.screen.settings.wearAppVersion
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

internal fun settingsCategoryTitle(category: WearSettingsCategory?): Int = when (category) {
    WearSettingsCategory.General -> R.string.app_settings
    WearSettingsCategory.Security -> R.string.configuration
    WearSettingsCategory.Advanced -> R.string.tools
    null -> R.string.settings
}

private enum class SettingsSection(val title: Int) {
    Updates(WearR.string.wear_settings_updates),
    LinksFiles(WearR.string.wear_settings_links_files),
    Diagnostics(WearR.string.wear_settings_diagnostics),
    AccessProfiles(WearR.string.wear_settings_access_profiles),
    MountIsolation(WearR.string.wear_settings_mount_isolation),
    LoggingPrivacy(WearR.string.wear_settings_logging_privacy),
    PrivilegesStartup(WearR.string.wear_settings_privileges_startup),
    ManagerMounts(WearR.string.wear_settings_manager_mounts),
    KernelMaintenance(WearR.string.wear_settings_kernel_maintenance),
}

private data class SettingsToggle(
    val section: SettingsSection,
    val label: Int,
    val summary: Int?,
    val checked: Boolean,
    val action: SettingsUiAction,
    val enabled: Boolean = true,
)

private data class SettingsPageLink(
    val section: SettingsSection,
    val label: Int,
    val route: WearRoute,
    val summary: String? = null,
    val enabled: Boolean = true,
)

private fun settingsToggleIcon(label: Int): ImageVector = when (label) {
    R.string.settings_check_manager_update -> Icons.Rounded.Update
    R.string.settings_check_beta_update -> Icons.Rounded.Science
    R.string.settings_check_module_update -> Icons.Rounded.Extension
    R.string.settings_soft_reboot -> Icons.Rounded.RestartAlt
    R.string.icon_switch_title -> Icons.Rounded.Apps
    R.string.settings_kernel_umount -> Icons.Rounded.DoNotDisturbOn
    R.string.settings_umount_modules_default -> Icons.Rounded.FolderDelete
    R.string.settings_sulog -> Icons.Rounded.Article
    R.string.settings_selinux_hide -> Icons.Rounded.Policy
    R.string.settings_adb_root -> Icons.Rounded.Adb
    R.string.settings_shell_su_adb_only -> Icons.Rounded.VerifiedUser
    R.string.settings_auto_jailbreak -> Icons.Rounded.ElectricalServices
    else -> Icons.Rounded.Settings
}

private fun settingsCategoryIcon(category: WearSettingsCategory): ImageVector = when (category) {
    WearSettingsCategory.General -> Icons.Rounded.Settings
    WearSettingsCategory.Security -> Icons.Rounded.Security
    WearSettingsCategory.Advanced -> Icons.Rounded.Build
}

private fun settingsRouteIcon(route: WearRoute): ImageVector = when (route) {
    WearRoute.DynamicManager -> Icons.Rounded.Security

    WearRoute.Color -> Icons.Rounded.Palette

    WearRoute.Dpi -> Icons.Rounded.FormatSize

    WearRoute.Logs -> Icons.Rounded.Article

    WearRoute.Bugreport -> Icons.Rounded.BugReport

    WearRoute.Templates -> Icons.Rounded.Fence

    WearRoute.Umount -> Icons.Rounded.FolderOff

    WearRoute.Uninstall -> Icons.Rounded.Delete

    is WearRoute.Selection -> when (route.selection) {
        WearSelection.TimeDisplay -> Icons.Rounded.Schedule
        WearSelection.ToastDisplay -> Icons.Rounded.ChatBubble
        WearSelection.ScreenShape -> Icons.Rounded.AspectRatio
        WearSelection.Language -> Icons.Rounded.Translate
        WearSelection.LinkMode -> Icons.Rounded.Language
        WearSelection.PickerMode -> Icons.Rounded.FolderOpen
        WearSelection.SuCompat -> Icons.Rounded.RemoveModerator
        WearSelection.Palette -> Icons.Rounded.Palette
        WearSelection.ColorSpec -> Icons.Rounded.Tune
    }

    else -> Icons.Rounded.Settings
}

@Composable
internal fun WearSettingsPage(
    state: SettingsUiState,
    status: KernelStatus,
    onAction: (SettingsUiAction) -> Unit,
    onOpen: (WearRoute) -> Unit,
    onBack: () -> Unit,
    category: WearSettingsCategory? = null,
    preferences: WearPreferences = WearPreferences(),
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    backToTop: Boolean = false,
) {
    val pickerSummary = pickerModeLabel(preferences.picker)
    val linkSummary = linkModeLabel(preferences.link)
    val suCompatSummary = listOf(
        suCompatModeLabel(state.suCompatMode),
        stringResource(
            when (state.suStatus) {
                "unsupported" -> R.string.feature_status_unsupported_summary
                "managed" -> R.string.feature_status_managed_summary
                "forced" -> R.string.feature_status_forced_summary
                else -> R.string.settings_sucompat_summary
            },
        ),
    ).joinToString(" · ")
    val version = wearAppVersion()
    WearList(onBack = onBack, listState = listState, backToTop = backToTop) { spec ->
        item { WearPageHeader(spec, stringResource(settingsCategoryTitle(category))) }
        if (category == null) {
            val categories = buildList {
                if (status.isFullFeatured) add(WearSettingsCategory.Security)
                add(WearSettingsCategory.General)
            }
            LazySegmentedColumn(categories, { it.name }) { entry ->
                WearSettingsJumpPageWidget(
                    spec,
                    stringResource(settingsCategoryTitle(entry)),
                    { onOpen(WearRoute.Settings(entry)) },
                    icon = settingsCategoryIcon(entry),
                )
            }
            SegmentedColumn(listOf(WearRoute.Color, WearRoute.Dpi), { it.toString() }) { route ->
                WearSettingsJumpPageWidget(
                    spec,
                    stringResource(if (route == WearRoute.Color) WearR.string.wear_appearance_theme else WearR.string.wear_display_touch),
                    { onOpen(route) },
                    icon = settingsRouteIcon(route),
                )
            }
            item {
                WearSettingsJumpPageWidget(spec, stringResource(R.string.tools), { onOpen(WearRoute.Settings(WearSettingsCategory.Advanced)) }, icon = Icons.Rounded.Build)
            }
            wearGroupGap("about-gap")
            item {
                WearSettingsJumpPageWidget(
                    spec,
                    stringResource(R.string.about),
                    { onOpen(WearRoute.About) },
                    icon = Icons.Rounded.Info,
                    description = version,
                )
            }
        } else {
            val toggles = buildList {
                if (category == WearSettingsCategory.General) {
                    add(
                        SettingsToggle(
                            SettingsSection.Updates,
                            R.string.settings_check_manager_update,
                            R.string.settings_check_manager_update_summary,
                            state.checkManagerUpdate,
                            SettingsUiAction.SetManagerUpdateCheck(!state.checkManagerUpdate),
                        ),
                    )
                    if (state.checkManagerUpdate) {
                        add(
                            SettingsToggle(
                                SettingsSection.Updates,
                                R.string.settings_check_beta_update,
                                R.string.settings_check_beta_update_summary,
                                state.checkBetaUpdate,
                                SettingsUiAction.SetBetaUpdateCheck(!state.checkBetaUpdate),
                            ),
                        )
                    }
                    add(
                        SettingsToggle(
                            SettingsSection.Updates,
                            R.string.settings_check_module_update,
                            R.string.settings_check_module_update_summary,
                            state.checkModuleUpdate,
                            SettingsUiAction.SetModuleUpdateCheck(!state.checkModuleUpdate),
                        ),
                    )
                }
                if (category == WearSettingsCategory.Security && status.isFullFeatured) {
                    add(
                        SettingsToggle(
                            SettingsSection.PrivilegesStartup,
                            R.string.settings_soft_reboot,
                            R.string.settings_soft_reboot_summary,
                            status.isLateLoadMode || state.useSoftReboot,
                            SettingsUiAction.SetUseSoftReboot(!state.useSoftReboot),
                        ),
                    )
                    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
                        add(
                            SettingsToggle(
                                SettingsSection.PrivilegesStartup,
                                R.string.settings_adb_root,
                                R.string.settings_adb_root_summary,
                                state.isAdbRootEnabled,
                                SettingsUiAction.SetAdbRoot(!state.isAdbRootEnabled),
                            ),
                        )
                    }
                    add(
                        SettingsToggle(
                            SettingsSection.PrivilegesStartup,
                            R.string.settings_shell_su_adb_only,
                            when (state.shellSuAdbOnlyStatus) {
                                "unsupported" -> R.string.feature_status_unsupported_summary
                                "managed" -> R.string.feature_status_managed_summary
                                "forced" -> R.string.feature_status_forced_summary
                                else -> R.string.settings_shell_su_adb_only_summary
                            },
                            state.isShellSuAdbOnlyEnabled,
                            SettingsUiAction.SetShellSuAdbOnly(!state.isShellSuAdbOnlyEnabled),
                            enabled = state.shellSuAdbOnlyStatus == "supported",
                        ),
                    )
                    add(
                        SettingsToggle(
                            SettingsSection.MountIsolation,
                            R.string.settings_kernel_umount,
                            R.string.settings_kernel_umount_summary,
                            state.isKernelUmountEnabled,
                            SettingsUiAction.SetKernelUmount(!state.isKernelUmountEnabled),
                        ),
                    )
                    add(
                        SettingsToggle(
                            SettingsSection.MountIsolation,
                            R.string.settings_umount_modules_default,
                            R.string.settings_umount_modules_default_summary,
                            state.defaultUmountModules,
                            SettingsUiAction.SetDefaultUmountModules(!state.defaultUmountModules),
                        ),
                    )
                    add(
                        SettingsToggle(
                            SettingsSection.LoggingPrivacy,
                            R.string.settings_sulog,
                            R.string.settings_sulog_summary,
                            state.isSuLogEnabled,
                            SettingsUiAction.SetSuLog(!state.isSuLogEnabled),
                        ),
                    )
                    add(
                        SettingsToggle(
                            SettingsSection.LoggingPrivacy,
                            R.string.settings_selinux_hide,
                            R.string.settings_selinux_hide_summary,
                            state.isSelinuxHideEnabled,
                            SettingsUiAction.SetSelinuxHide(!state.isSelinuxHideEnabled),
                        ),
                    )
                }
                if (category == WearSettingsCategory.Advanced && status.isFullFeatured) {
                    if (status.isLateLoadMode) {
                        add(
                            SettingsToggle(
                                SettingsSection.PrivilegesStartup,
                                R.string.settings_auto_jailbreak,
                                R.string.settings_auto_jailbreak_summary,
                                state.autoJailbreakEnabled,
                                SettingsUiAction.SetAutoJailbreak(!state.autoJailbreakEnabled),
                            ),
                        )
                    }
                }
            }
            val pages = buildList {
                if (category == WearSettingsCategory.General) {
                    add(
                        SettingsPageLink(
                            SettingsSection.LinksFiles,
                            WearR.string.wear_link_mode,
                            WearRoute.Selection(WearSelection.LinkMode),
                            linkSummary,
                        ),
                    )
                    add(
                        SettingsPageLink(
                            SettingsSection.LinksFiles,
                            WearR.string.wear_picker_mode,
                            WearRoute.Selection(WearSelection.PickerMode),
                            pickerSummary,
                        ),
                    )
                }
                if (category == WearSettingsCategory.Security && status.isFullFeatured) {
                    add(
                        SettingsPageLink(
                            SettingsSection.AccessProfiles,
                            R.string.settings_sucompat,
                            WearRoute.Selection(WearSelection.SuCompat),
                            suCompatSummary,
                            enabled = state.suStatus == "supported",
                        ),
                    )
                    add(SettingsPageLink(SettingsSection.AccessProfiles, R.string.settings_profile_template, WearRoute.Templates))
                }
                if (category == WearSettingsCategory.Advanced) {
                    if (status.isFullFeatured) add(SettingsPageLink(SettingsSection.Diagnostics, R.string.sulog, WearRoute.Logs))
                    add(SettingsPageLink(SettingsSection.Diagnostics, R.string.send_log, WearRoute.Bugreport))
                    if (status.isFullFeatured) {
                        add(SettingsPageLink(SettingsSection.ManagerMounts, R.string.dynamic_manager_title, WearRoute.DynamicManager))
                        if (state.isKernelUmountEnabled) add(SettingsPageLink(SettingsSection.ManagerMounts, R.string.umount_path_manager, WearRoute.Umount))
                    }
                    if (status.isFullFeatured && status.lkmMode == true && !status.isLateLoadMode) add(SettingsPageLink(SettingsSection.KernelMaintenance, R.string.settings_uninstall, WearRoute.Uninstall))
                }
            }
            SettingsSection.entries.forEach { section ->
                val sectionToggles = toggles.filter {
                    it.section == section && when (it.label) {
                        R.string.settings_soft_reboot -> !status.isLateLoadMode
                        else -> true
                    }
                }
                val sectionPages = pages.filter { it.section == section }
                if (sectionToggles.isNotEmpty() || sectionPages.isNotEmpty()) {
                    if (category != WearSettingsCategory.Advanced) {
                        item(key = section.name) { WearSectionHeader(spec, stringResource(section.title)) }
                    }
                    LazySegmentedColumn(sectionToggles, { it.label }) { toggle ->
                        val featureStatus = when (toggle.label) {
                            R.string.settings_kernel_umount -> state.kernelUmountStatus
                            R.string.settings_sulog -> state.sulogStatus
                            R.string.settings_selinux_hide -> state.selinuxHideStatus
                            R.string.settings_adb_root -> state.adbRootStatus
                            else -> null
                        }
                        val summary = when (featureStatus) {
                            "unsupported" -> R.string.feature_status_unsupported_summary
                            "managed" -> R.string.feature_status_managed_summary
                            "forced" -> R.string.feature_status_forced_summary
                            else -> toggle.summary
                        }
                        WearSettingsSwitchWidget(
                            spec,
                            stringResource(toggle.label),
                            toggle.checked,
                            { onAction(toggle.action) },
                            enabled = toggle.enabled && (featureStatus == null || featureStatus == "supported"),
                            icon = settingsToggleIcon(toggle.label),
                            secondaryLabel = summary?.let { stringResource(it) },
                        )
                    }
                    LazySegmentedColumn(sectionPages, { it.label }) { entry ->
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(entry.label),
                            { onOpen(entry.route) },
                            icon = settingsRouteIcon(entry.route),
                            enabled = entry.enabled,
                            description = entry.summary ?: when (entry.route) {
                                WearRoute.Templates -> stringResource(R.string.settings_profile_template_summary)
                                WearRoute.DynamicManager -> stringResource(R.string.dynamic_manager_settings_summary)
                                WearRoute.Umount -> stringResource(R.string.umount_path_manager_summary)
                                else -> null
                            },
                        )
                    }
                }
            }
        }
    }
}
