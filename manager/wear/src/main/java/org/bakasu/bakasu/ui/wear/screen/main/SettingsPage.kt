package org.bakasu.bakasu.ui.wear.screen.main

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Adb
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fence
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.KernelStatus
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.ui.util.SettingPresentation
import org.bakasu.bakasu.ui.util.SettingsPresentation
import org.bakasu.bakasu.ui.util.appVersionLabel
import org.bakasu.bakasu.ui.viewmodel.PreferencesViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.SelectionType
import org.bakasu.bakasu.ui.wear.SettingsCategory
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.groupGap
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.screen.module.linkModeLabel
import org.bakasu.bakasu.ui.wear.screen.module.pickerModeLabel
import org.bakasu.bakasu.ui.wear.screen.module.suCompatModeLabel
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

private enum class SettingsSection(@StringRes val title: Int) {
    Updates(AppR.string.wear_settings_updates),
    LinksFiles(AppR.string.wear_settings_links_files),
    Diagnostics(AppR.string.wear_settings_diagnostics),
    AccessProfiles(AppR.string.wear_settings_access_profiles),
    MountIsolation(AppR.string.wear_settings_mount_isolation),
    LoggingPrivacy(AppR.string.wear_settings_logging_privacy),
    PrivilegesStartup(AppR.string.wear_settings_privileges_startup),
    ManagerMounts(AppR.string.wear_settings_manager_mounts),
    KernelMaintenance(AppR.string.wear_settings_kernel_maintenance),
}

private data class SettingsToggle(
    val section: SettingsSection,
    val setting: SettingPresentation<Boolean>,
    val icon: ImageVector,
    @param:StringRes val summaryArgument: Int? = null,
)

private data class SettingsPageLink(
    val section: SettingsSection,
    val route: Route,
    @StringRes val label: Int = route.titleResource,
    val summary: String? = null,
    val enabled: Boolean = true,
)

private fun settingsRouteIcon(route: Route): ImageVector = when (route) {
    Route.DynamicManager -> Icons.Rounded.Security
    Route.Color -> Icons.Rounded.Palette
    Route.Dpi -> Icons.Rounded.FormatSize
    Route.Proxy -> Icons.Rounded.Lan
    Route.GitHubLogin -> Icons.Rounded.Key
    Route.Logs -> Icons.AutoMirrored.Rounded.Article
    Route.Bugreport -> Icons.Rounded.BugReport
    Route.Templates -> Icons.Rounded.Fence
    Route.Umount -> Icons.Rounded.FolderOff
    Route.Uninstall -> Icons.Rounded.Delete
    is Route.Selection -> route.selection.icon
    else -> Icons.Rounded.Settings
}

@Composable
fun SettingsPage(
    state: SettingsUiState,
    status: KernelStatus,
    onAction: (SettingsUiAction) -> Unit,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
    category: SettingsCategory? = null,
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    backToTop: Boolean = false,
) {
    val preferences = if (category == SettingsCategory.General) {
        koinActivityViewModel<PreferencesViewModel>().state.collectAsStateWithLifecycle().value
    } else {
        null
    }
    val pickerSummary = preferences?.let { pickerModeLabel(it.picker) }
    val linkSummary = preferences?.let { linkModeLabel(it.link) }
    val version = appVersionLabel()
    ScreenList(onBack = onBack, listState = listState, backToTop = backToTop) { spec ->
        item { PageHeader(spec, stringResource(category?.title ?: R.string.settings)) }
        if (category == null) {
            val categories = buildList {
                if (status.isFullFeatured) add(SettingsCategory.Security)
                add(SettingsCategory.General)
            }
            lazySegmentedColumn(categories, { it.name }) { entry ->
                SettingsJumpPageWidget(
                    spec,
                    stringResource(entry.title),
                    { onOpen(Route.Settings(entry)) },
                    icon = entry.icon,
                )
            }
            lazySegmentedColumn(
                listOf(Route.Color, Route.Dpi),
                { it: Route -> it.toString() },
                { route ->
                    SettingsJumpPageWidget(
                        spec,
                        stringResource(if (route == Route.Color) AppR.string.wear_appearance_theme else route.titleResource),
                        { onOpen(route) },
                        icon = settingsRouteIcon(route),
                    )
                },
            )
            item {
                val advanced = SettingsCategory.Advanced
                SettingsJumpPageWidget(spec, stringResource(advanced.title), { onOpen(Route.Settings(advanced)) }, icon = advanced.icon)
            }
            groupGap("about-gap")
            item {
                SettingsJumpPageWidget(
                    spec,
                    stringResource(Route.About.titleResource),
                    { onOpen(Route.About) },
                    icon = Icons.Rounded.Info,
                    description = version,
                )
            }
        } else {
            val settings = SettingsPresentation(state, status, ManagerDevice.WEAR, Build.VERSION.SDK_INT)
            val toggles = when (category) {
                SettingsCategory.General -> listOf(
                    SettingsToggle(SettingsSection.Updates, settings.managerUpdate, Icons.Rounded.Update),
                    SettingsToggle(SettingsSection.Updates, settings.betaUpdate, Icons.Rounded.Science),
                    SettingsToggle(SettingsSection.Updates, settings.moduleUpdate, Icons.Rounded.Extension),
                )

                SettingsCategory.Security -> listOf(
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.softReboot, Icons.Rounded.RestartAlt),
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.adbRoot, Icons.Rounded.Adb),
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.shellSuAdbOnly, Icons.Rounded.VerifiedUser),
                    SettingsToggle(SettingsSection.MountIsolation, settings.kernelUmount, Icons.Rounded.DoNotDisturbOn),
                    SettingsToggle(SettingsSection.MountIsolation, settings.defaultUmountModules, Icons.Rounded.FolderDelete),
                    SettingsToggle(SettingsSection.LoggingPrivacy, settings.suLog, Icons.AutoMirrored.Rounded.Article),
                    SettingsToggle(SettingsSection.LoggingPrivacy, settings.selinuxHide, Icons.Rounded.Policy),
                )

                SettingsCategory.Advanced -> listOf(
                    SettingsToggle(SettingsSection.PrivilegesStartup, settings.autoJailbreak, Icons.Rounded.ElectricalServices, R.string.magica_name),
                )
            }
            val pages = buildList {
                if (category == SettingsCategory.General) {
                    add(SettingsPageLink(SettingsSection.Updates, Route.Proxy))
                    add(SettingsPageLink(SettingsSection.Updates, Route.GitHubLogin))
                    add(
                        SettingsPageLink(
                            SettingsSection.LinksFiles,
                            Route.Selection(SelectionType.LinkMode),
                            summary = linkSummary,
                        ),
                    )
                    add(
                        SettingsPageLink(
                            SettingsSection.LinksFiles,
                            Route.Selection(SelectionType.PickerMode),
                            summary = pickerSummary,
                        ),
                    )
                }
                if (category == SettingsCategory.Security && settings.suCompat.visible) {
                    add(
                        SettingsPageLink(
                            SettingsSection.AccessProfiles,
                            Route.Selection(SelectionType.SuCompat),
                            enabled = settings.suCompat.enabled,
                        ),
                    )
                }
                if (category == SettingsCategory.Security && status.isFullFeatured) {
                    add(SettingsPageLink(SettingsSection.AccessProfiles, Route.Templates, label = R.string.settings_profile_template))
                }
                if (category == SettingsCategory.Advanced) {
                    if (status.isFullFeatured) add(SettingsPageLink(SettingsSection.Diagnostics, Route.Logs))
                    add(SettingsPageLink(SettingsSection.Diagnostics, Route.Bugreport))
                    if (status.isFullFeatured) {
                        add(SettingsPageLink(SettingsSection.ManagerMounts, Route.DynamicManager))
                        if (settings.kernelUmount.value) add(SettingsPageLink(SettingsSection.ManagerMounts, Route.Umount))
                    }
                    if (status.isFullFeatured && status.lkmMode == true && !status.isLateLoadMode) add(SettingsPageLink(SettingsSection.KernelMaintenance, Route.Uninstall))
                }
            }
            SettingsSection.entries.forEach { section ->
                val sectionToggles = toggles.filter { it.section == section && it.setting.visible }
                val sectionPages = pages.filter { it.section == section }
                if (sectionToggles.isNotEmpty() || sectionPages.isNotEmpty()) {
                    if (category != SettingsCategory.Advanced) {
                        item(key = section.name) { SectionHeader(spec, stringResource(section.title)) }
                    }
                    lazySegmentedColumn(sectionToggles, { it.setting.title }) { toggle ->
                        val setting = toggle.setting
                        SettingsSwitchWidget(
                            spec,
                            stringResource(setting.title),
                            setting.value,
                            { onAction(setting.action(it)) },
                            enabled = setting.enabled,
                            icon = toggle.icon,
                            secondaryLabel = toggle.summaryArgument?.let { stringResource(setting.summary, stringResource(it)) }
                                ?: stringResource(setting.summary),
                        )
                    }
                    lazySegmentedColumn(sectionPages, { it.label }) { entry ->
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(entry.label),
                            { onOpen(entry.route) },
                            icon = settingsRouteIcon(entry.route),
                            enabled = entry.enabled,
                            description = entry.summary ?: when (entry.route) {
                                Route.Selection(SelectionType.SuCompat) -> listOf(
                                    suCompatModeLabel(settings.suCompat.value),
                                    stringResource(settings.suCompat.summary),
                                ).joinToString(" · ")

                                Route.Proxy -> stringResource(R.string.proxy_summary)

                                Route.GitHubLogin -> stringResource(R.string.actions_token_description)

                                Route.Templates -> stringResource(R.string.settings_profile_template_summary)

                                Route.DynamicManager -> stringResource(R.string.dynamic_manager_settings_summary)

                                Route.Umount -> stringResource(R.string.umount_path_manager_summary)

                                else -> null
                            },
                        )
                    }
                }
            }
        }
    }
}
