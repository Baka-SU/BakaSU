package org.bakasu.bakasu.ui.wear.screen.main

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adb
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
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.ui.util.SettingPresentation
import org.bakasu.bakasu.ui.util.SettingsPresentation
import org.bakasu.bakasu.ui.util.appVersionLabel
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
    val setting: SettingPresentation<Boolean>,
    val icon: ImageVector,
)

private data class SettingsPageLink(
    val section: SettingsSection,
    val label: Int,
    val route: WearRoute,
    val summary: String? = null,
    val enabled: Boolean = true,
)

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
    val version = appVersionLabel()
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
            val settings = SettingsPresentation(state, status, ManagerDevice.WEAR, Build.VERSION.SDK_INT)
            val toggles = when (category) {
                WearSettingsCategory.General -> listOf(
                    SettingsToggle(SettingsSection.Updates, settings.managerUpdate, Icons.Rounded.Update),
                    SettingsToggle(SettingsSection.Updates, settings.betaUpdate, Icons.Rounded.Science),
                    SettingsToggle(SettingsSection.Updates, settings.moduleUpdate, Icons.Rounded.Extension),
                )

                WearSettingsCategory.Security -> listOf(
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.softReboot, Icons.Rounded.RestartAlt),
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.adbRoot, Icons.Rounded.Adb),
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.shellSuAdbOnly, Icons.Rounded.VerifiedUser),
                    SettingsToggle(SettingsSection.MountIsolation, settings.kernelUmount, Icons.Rounded.DoNotDisturbOn),
                    SettingsToggle(SettingsSection.MountIsolation, settings.defaultUmountModules, Icons.Rounded.FolderDelete),
                    SettingsToggle(SettingsSection.LoggingPrivacy, settings.suLog, Icons.Rounded.Article),
                    SettingsToggle(SettingsSection.LoggingPrivacy, settings.selinuxHide, Icons.Rounded.Policy),
                )

                WearSettingsCategory.Advanced -> listOf(
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.autoJailbreak, Icons.Rounded.ElectricalServices),
                )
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
                if (category == WearSettingsCategory.Security && settings.suCompat.visible) {
                    add(
                        SettingsPageLink(
                            SettingsSection.AccessProfiles,
                            settings.suCompat.title,
                            WearRoute.Selection(WearSelection.SuCompat),
                            enabled = settings.suCompat.enabled,
                        ),
                    )
                }
                if (category == WearSettingsCategory.Security && status.isFullFeatured) {
                    add(SettingsPageLink(SettingsSection.AccessProfiles, R.string.settings_profile_template, WearRoute.Templates))
                }
                if (category == WearSettingsCategory.Advanced) {
                    if (status.isFullFeatured) add(SettingsPageLink(SettingsSection.Diagnostics, R.string.sulog, WearRoute.Logs))
                    add(SettingsPageLink(SettingsSection.Diagnostics, R.string.send_log, WearRoute.Bugreport))
                    if (status.isFullFeatured) {
                        add(SettingsPageLink(SettingsSection.ManagerMounts, R.string.dynamic_manager_title, WearRoute.DynamicManager))
                        if (settings.kernelUmount.value) add(SettingsPageLink(SettingsSection.ManagerMounts, R.string.umount_path_manager, WearRoute.Umount))
                    }
                    if (status.isFullFeatured && status.lkmMode == true && !status.isLateLoadMode) add(SettingsPageLink(SettingsSection.KernelMaintenance, R.string.settings_uninstall, WearRoute.Uninstall))
                }
            }
            SettingsSection.entries.forEach { section ->
                val sectionToggles = toggles.filter { it.section == section && it.setting.visible }
                val sectionPages = pages.filter { it.section == section }
                if (sectionToggles.isNotEmpty() || sectionPages.isNotEmpty()) {
                    if (category != WearSettingsCategory.Advanced) {
                        item(key = section.name) { WearSectionHeader(spec, stringResource(section.title)) }
                    }
                    LazySegmentedColumn(sectionToggles, { it.setting.title }) { toggle ->
                        val setting = toggle.setting
                        WearSettingsSwitchWidget(
                            spec,
                            stringResource(setting.title),
                            setting.value,
                            { onAction(setting.action(it)) },
                            enabled = setting.enabled,
                            icon = toggle.icon,
                            secondaryLabel = stringResource(setting.summary),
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
                                WearRoute.Selection(WearSelection.SuCompat) -> listOf(
                                    suCompatModeLabel(settings.suCompat.value),
                                    stringResource(settings.suCompat.summary),
                                ).joinToString(" · ")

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
