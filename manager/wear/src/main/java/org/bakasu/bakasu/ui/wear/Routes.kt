package org.bakasu.bakasu.ui.wear

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Square
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ModuleShortcutType
import org.bakasu.bakasu.ui.wear.screen.susfs.SuSFSSection as SuSFSSectionType
import org.bakasu.bakasu.ui.wear.screen.susfs.SuSFSUidFilter as SuSFSUidFilterType
import org.bakasu.bakasu.wear.R as AppR

@Serializable
enum class SettingsCategory(
    @StringRes val title: Int,
    val icon: ImageVector,
    val needsRoot: Boolean = true,
) {
    General(R.string.app_settings, Icons.Rounded.Settings, needsRoot = false),
    Security(R.string.configuration, Icons.Rounded.Security),
    Advanced(R.string.tools, Icons.Rounded.Build),
}

@Serializable
enum class OperationsPage { Home, SuperUser, Modules, Logs, Repository, DynamicManagerApps, Umount, Templates, TemplateChoice, SuSFS, SuSFSSection, SuSFSAdd, SuSFSUidFilter }

@Serializable
enum class SelectionType(
    @StringRes val title: Int,
    val icon: ImageVector,
    val displayIcon: ImageVector = icon,
    val needsRoot: Boolean = false,
    val optionIcon: (String) -> ImageVector = { icon },
) {
    PickerMode(AppR.string.wear_picker_mode, Icons.Rounded.FolderOpen, optionIcon = { value ->
        if (value == "auto") Icons.Rounded.AutoAwesome else Icons.Rounded.FolderOpen
    }),
    LinkMode(AppR.string.wear_link_mode, Icons.Rounded.Language, optionIcon = { value ->
        when (value) {
            "webview" -> Icons.Rounded.Watch
            "phone" -> Icons.Rounded.Smartphone
            else -> Icons.Rounded.AutoAwesome
        }
    }),
    ScreenShape(AppR.string.wear_screen_shape, Icons.Rounded.AspectRatio, optionIcon = { value ->
        when (value) {
            "round" -> Icons.Rounded.Circle
            "square" -> Icons.Rounded.Square
            else -> Icons.Rounded.AutoAwesome
        }
    }),
    Language(R.string.settings_language, Icons.Rounded.Translate),
    SuCompat(R.string.settings_sucompat, Icons.Rounded.RemoveModerator, needsRoot = true),
    Palette(R.string.dynamic_palette_style, Icons.Rounded.Palette),
    ColorSpec(R.string.dynamic_color_spec, Icons.Rounded.Tune, displayIcon = Icons.Rounded.Palette),
    TimeDisplay(AppR.string.wear_time_display, Icons.Rounded.Schedule),
}

@Serializable
enum class ProfileChoiceType(@StringRes val label: Int) {
    Groups(R.string.profile_groups),
    Capabilities(R.string.profile_capabilities),
    Namespace(R.string.profile_namespace),
    Flags(R.string.profile_flags),
}

@Serializable
enum class ActionsSourceField(@StringRes val label: Int, val icon: ImageVector) {
    Workflow(R.string.actions_workflow, Icons.Rounded.PlayArrow),
    Branch(R.string.actions_branch, Icons.Rounded.AccountTree),
    Artifact(R.string.actions_artifact, Icons.Rounded.Inventory2),
}

@Serializable
sealed interface Route : NavKey {
    @get:StringRes
    val titleResource: Int

    @Serializable
    data object Main : Route {
        override val titleResource get() = R.string.home
    }

    @Serializable
    data class Operations(val page: OperationsPage, val susfsSection: String = "") : Route {
        override val titleResource get() = AppR.string.wear_operations
    }

    @Serializable
    data class Module(val id: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.module
    }

    @Serializable
    data class ModuleAction(val id: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.action
    }

    @Serializable
    data class ModuleShortcutAdd(val id: String, val type: ModuleShortcutType = ModuleShortcutType.Action) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.module_shortcut_title
    }

    @Serializable
    data class ModuleUpdate(val id: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.module_update
    }

    @Serializable
    data class ModuleChangelog(val id: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.module_changelog
    }

    @Serializable
    data class ActionsSource(val id: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.actions_source_title
    }

    @Serializable
    data class ActionsBuilds(val id: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.actions_select_build
    }

    @Serializable
    data class ModuleInstall(val uri: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.confirm_installation
    }

    @Serializable
    data object ModuleSort : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_sort
    }

    @Serializable
    data object ModuleRepo : Route, NeedsRoot {
        override val titleResource get() = R.string.module_repo
    }

    @Serializable
    data object ModuleRepoSearch : Route, NeedsRoot {
        override val titleResource get() = R.string.search_modules
    }

    @Serializable
    data object ModuleRepoSearchResults : Route, NeedsRoot {
        override val titleResource get() = R.string.search_modules
    }

    @Serializable
    data object ModuleRepoSort : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_sort
    }

    @Serializable
    data object Downloads : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_downloads
    }

    @Serializable
    data class Download(val moduleId: String, val downloadId: Int? = null) :
        Route,
        NeedsRoot {
        override val titleResource get() = AppR.string.wear_downloads
    }

    @Serializable
    data object RepositorySources : Route, NeedsRoot {
        override val titleResource get() = R.string.repo_manage
    }

    @Serializable
    data object AddRepository : Route, NeedsRoot {
        override val titleResource get() = R.string.repo_add_repository
    }

    @Serializable
    data class RepositorySource(val url: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.repo_configure
    }

    @Serializable
    data class OnlineModule(val id: String, val repositoryUrl: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.module_repo
    }

    @Serializable
    data class OnlineModuleSection(val id: String, val repositoryUrl: String, val section: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.module_repo
    }

    @Serializable
    data class OnlineModuleDownload(
        val name: String,
        val fileName: String,
        val url: String,
        val size: Long,
        val sha256: String,
        val update: Boolean = false,
        val verificationRequired: Boolean = false,
        val iconUrl: String? = null,
        val iconOrigin: String? = null,
        val moduleId: String? = null,
    ) : Route,
        NeedsRoot {
        override val titleResource get() = R.string.install
    }

    @Serializable
    data object ModuleSearch : Route, NeedsRoot {
        override val titleResource get() = R.string.search_modules
    }

    @Serializable
    data object ModuleSearchResults : Route, NeedsRoot {
        override val titleResource get() = R.string.search_modules
    }

    @Serializable
    data class App(val uid: Int, val packageName: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.profile
    }

    @Serializable
    data class AffectedApps(val uid: Int, val packageName: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.affected_applications
    }

    @Serializable
    data class AppProfileMode(val uid: Int, val packageName: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.profile
    }

    @Serializable
    data class AppProfileTemplateChoice(val uid: Int, val packageName: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.profile_template
    }

    @Serializable
    data class AppProfileTemplateSearch(val uid: Int, val packageName: String, val query: String = "") :
        Route,
        NeedsRoot {
        override val titleResource get() = AppR.string.wear_template_search
    }

    @Serializable
    data class AppProfileTemplateResults(val uid: Int, val packageName: String, val query: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = AppR.string.wear_template_search
    }

    @Serializable
    data class AppProfileCustom(val uid: Int, val packageName: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.profile_custom
    }

    @Serializable
    data object AppFilter : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_filter_sort
    }

    @Serializable
    data object AppSearch : Route, NeedsRoot {
        override val titleResource get() = R.string.search_apps
    }

    @Serializable
    data object AppSearchResults : Route, NeedsRoot {
        override val titleResource get() = R.string.search_apps
    }

    @Serializable
    data object Logs : Route, NeedsRoot {
        override val titleResource get() = R.string.sulog
    }

    @Serializable
    data object HomeVersionInfo : Route {
        override val titleResource get() = R.string.home_version_info
    }

    @Serializable
    data object HomeStatusInfo : Route {
        override val titleResource get() = R.string.home_status_info
    }

    @Serializable
    data object AllowlistBackup : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_allowlist_backup
    }

    @Serializable
    data object LogOptions : Route, NeedsRoot {
        override val titleResource get() = R.string.sulog_filter_title
    }

    @Serializable
    data class LogEntry(val key: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = R.string.sulog
    }

    @Serializable
    data object LogSearch : Route, NeedsRoot {
        override val titleResource get() = R.string.sulog_search_placeholder
    }

    @Serializable
    data object LogSearchResults : Route, NeedsRoot {
        override val titleResource get() = R.string.sulog_search_placeholder
    }

    @Serializable
    data class Settings(val category: SettingsCategory) : Route {
        override val titleResource get() = category.title
    }

    @Serializable
    data class Selection(val selection: SelectionType) : Route {
        override val titleResource get() = selection.title
    }

    @Serializable
    data object Color : Route {
        override val titleResource get() = R.string.theme_color
    }

    @Serializable
    data object CustomColor : Route {
        override val titleResource get() = R.string.theme_color
    }

    @Serializable
    data object Dpi : Route {
        override val titleResource get() = AppR.string.wear_display_touch
    }

    @Serializable
    data object Proxy : Route {
        override val titleResource get() = R.string.settings_set_proxy
    }

    @Serializable
    data object GitHubLogin : Route {
        override val titleResource get() = R.string.actions_token_title
    }

    @Serializable
    data object Templates : Route, NeedsRoot {
        override val titleResource get() = R.string.manage_app_profile
    }

    @Serializable
    data object TemplateSearch : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_template_search
    }

    @Serializable
    data object TemplateSearchResults : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_template_search
    }

    @Serializable
    data class TemplateEditor(val id: String, val readOnly: Boolean, val creation: Boolean) :
        Route,
        NeedsRoot {
        override val titleResource get() = when {
            creation -> R.string.app_profile_template_create
            readOnly -> R.string.app_profile_template_view
            else -> R.string.app_profile_template_edit
        }
    }

    @Serializable
    data object SuSFS : Route, NeedsRoot {
        override val titleResource get() = R.string.susfs_config_title
    }

    @Serializable
    data object DynamicManager : Route, DynamicManagerRoute {
        override val titleResource get() = R.string.dynamic_manager_title
    }

    @Serializable
    data object DynamicManagerManual : Route, DynamicManagerRoute {
        override val titleResource get() = R.string.dynamic_manager_manual_config
    }

    @Serializable
    data object DynamicManagerApps : Route, DynamicManagerRoute {
        override val titleResource get() = R.string.search_apps
    }

    @Serializable
    data object DynamicManagerSearch : Route, DynamicManagerRoute {
        override val titleResource get() = R.string.search_apps
    }

    @Serializable
    data object DynamicManagerSearchResults : Route, DynamicManagerRoute {
        override val titleResource get() = R.string.search_apps
    }

    @Serializable
    data object Umount : Route, NeedsRoot {
        override val titleResource get() = R.string.umount_path_manager
    }

    @Serializable
    data object AddUmount : Route, NeedsRoot {
        override val titleResource get() = R.string.add_umount_path
    }

    @Serializable
    data object UmountSearch : Route, NeedsRoot {
        override val titleResource get() = AppR.string.wear_search_umount_paths
    }

    @Serializable
    data class UmountSearchResults(val query: String) :
        Route,
        NeedsRoot {
        override val titleResource get() = AppR.string.wear_search_umount_paths
    }

    @Serializable
    data object Uninstall : Route, NeedsRoot {
        override val titleResource get() = R.string.settings_uninstall
    }

    @Serializable
    data class UninstallFlash(val restore: Boolean) : Route {
        override val titleResource get() = R.string.settings_uninstall
    }

    @Serializable
    data object KernelInstall : Route {
        override val titleResource get() = R.string.install
    }

    @Serializable
    data object LkmInstall : Route {
        override val titleResource get() = R.string.Lkm_install_methods
    }

    @Serializable
    data class Ak3Install(val uri: String? = null) : Route {
        override val titleResource get() = R.string.GKI_install_methods
    }

    @Serializable
    data class BootFlash(
        val bootUri: String?,
        val lkmUri: String?,
        val kmi: String?,
        val ota: Boolean,
        val partition: String?,
        val allowShell: Boolean,
        val enableAdb: Boolean,
        val forceBackup: Boolean,
    ) : Route {
        override val titleResource get() = R.string.install
    }

    @Serializable
    data class KernelFlash(val uri: String, val slot: String?, val skipKsud: Boolean) : Route {
        override val titleResource get() = R.string.install
    }

    @Serializable
    data object Reboot : Route, NeedsRoot {
        override val titleResource get() = R.string.reboot
    }

    @Serializable
    data object Bugreport : Route {
        override val titleResource get() = R.string.send_log
    }

    @Serializable
    data object About : Route {
        override val titleResource get() = R.string.about
    }

    @Serializable
    data object Licenses : Route {
        override val titleResource get() = R.string.open_source_license
    }

    @Serializable
    data class LicenseDetail(val index: Int) : Route {
        override val titleResource get() = R.string.open_source_license
    }

    @Serializable
    data class Browser(val url: String) : Route {
        override val titleResource get() = AppR.string.wear_web_page
    }

    /** Destinations in a feature's Navigation 3 stack; its owner retains drafts and operations. */
    @Serializable
    sealed interface SubPage : Route

    @Serializable
    data object ProfileFields : SubPage {
        override val titleResource get() = R.string.profile_custom
    }

    @Serializable
    data class ProfileChoice(val choice: ProfileChoiceType) : SubPage {
        override val titleResource get() = choice.label
    }

    @Serializable
    data object RepositoryApi : SubPage {
        override val titleResource get() = R.string.repo_api_type
    }

    @Serializable
    data object ActionsMode : SubPage {
        override val titleResource get() = R.string.actions_update_source
    }

    @Serializable
    data class ActionsChoice(val field: ActionsSourceField) : SubPage {
        override val titleResource get() = field.label
    }

    @Serializable
    data object ActionsEvents : SubPage {
        override val titleResource get() = R.string.actions_events
    }

    @Serializable
    data object ActionsReview : SubPage {
        override val titleResource get() = R.string.confirm_installation
    }

    @Serializable
    data object LkmPartition : SubPage {
        override val titleResource get() = R.string.install_select_partition
    }

    @Serializable
    data object LkmKmi : SubPage {
        override val titleResource get() = R.string.select_kmi
    }

    @Serializable
    data object SuSFSStatus : SubPage {
        override val titleResource get() = R.string.susfs_tab_status
    }

    @Serializable
    data object SuSFSCapabilities : SubPage {
        override val titleResource get() = R.string.susfs_status_enabled_features
    }

    @Serializable
    data class SuSFSSection(val section: String) : SubPage {
        override val titleResource get() = SuSFSSectionType.valueOf(section).title
    }

    @Serializable
    data class SuSFSAdd(val section: String) : SubPage {
        override val titleResource get() = SuSFSSectionType.valueOf(section).addTitle
    }

    @Serializable
    data class SuSFSDetail(val section: String, val path: String) : SubPage {
        override val titleResource get() = R.string.susfs_entry_detail
    }

    @Serializable
    data class SuSFSUidFilter(val filter: String) : SubPage {
        override val titleResource get() = SuSFSUidFilterType.valueOf(filter).info.title
    }

    @Serializable
    data object SuSFSUname : SubPage {
        override val titleResource get() = R.string.susfs_standard_uname
    }

    @Serializable
    data object SuSFSSlots : SubPage {
        override val titleResource get() = R.string.susfs_standard_uname_tab_slot_info
    }

    @Serializable
    data object SuSFSCmdline : SubPage {
        override val titleResource get() = R.string.susfs_standard_cmdline_or_bootconfig
    }

    @Serializable
    data class SuSFSEntryChoice(val choice: String) : SubPage {
        override val titleResource get() = if (choice == "uid") R.string.susfs_redirect_uid_scheme else R.string.susfs_entry_select_subtype
    }

    @Serializable
    data object OperationStatus : SubPage {
        override val titleResource get() = R.string.install
    }

    @Serializable
    data object OperationLog : SubPage {
        override val titleResource get() = AppR.string.wear_full_log
    }
}

interface NeedsRoot

interface DynamicManagerRoute : NeedsRoot

val Route.needsRoot: Boolean
    get() = when (this) {
        is NeedsRoot -> true
        is Route.Operations -> page != OperationsPage.Home
        is Route.Settings -> category.needsRoot
        is Route.Selection -> selection.needsRoot
        else -> false
    }
