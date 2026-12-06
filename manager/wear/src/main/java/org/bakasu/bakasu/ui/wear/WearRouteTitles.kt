package org.bakasu.bakasu.ui.wear

import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.wear.screen.main.settingsCategoryTitle
import org.bakasu.bakasu.ui.wear.screen.susfs.WearSuSFSKstatFields
import org.bakasu.bakasu.ui.wear.screen.susfs.WearSuSFSSection
import org.bakasu.bakasu.ui.wear.screen.susfs.WearSuSFSUidFilter
import org.bakasu.bakasu.wear.R as WearR

/** Titles come from navigation, including when a restored list starts below its header. */
internal fun WearRoute.titleResource(mainTitle: Int): Int = when (this) {
    WearRoute.Main -> mainTitle

    is WearRoute.Operations -> WearR.string.wear_operations

    is WearRoute.Module -> R.string.module

    is WearRoute.ModuleAction -> R.string.action

    is WearRoute.ModuleUpdate -> R.string.module_update

    is WearRoute.ModuleChangelog -> R.string.module_changelog

    is WearRoute.ModuleInstall -> R.string.confirm_installation

    WearRoute.ModuleSort, WearRoute.ModuleRepoSort -> WearR.string.wear_sort

    WearRoute.Downloads, is WearRoute.Download -> WearR.string.wear_downloads

    WearRoute.RepositorySources -> R.string.repo_manage

    WearRoute.AddRepository -> R.string.repo_add_repository

    is WearRoute.RepositorySource -> R.string.repo_configure

    WearRoute.ModuleRepo, is WearRoute.OnlineModule, is WearRoute.OnlineModuleSection -> R.string.module_repo

    WearRoute.ModuleRepoSearch, WearRoute.ModuleRepoSearchResults, WearRoute.ModuleSearch, WearRoute.ModuleSearchResults -> R.string.search_modules

    is WearRoute.OnlineModuleDownload -> R.string.install

    is WearRoute.App -> R.string.profile

    is WearRoute.AffectedApps -> R.string.affected_applications

    is WearRoute.AppActions -> WearR.string.wear_app_operations

    is WearRoute.AppProfileMode -> R.string.profile

    is WearRoute.AppProfileTemplateChoice -> R.string.profile_template

    is WearRoute.AppProfileTemplateSearch, is WearRoute.AppProfileTemplateResults -> WearR.string.wear_template_search

    is WearRoute.AppProfileCustom -> R.string.profile_custom

    WearRoute.AppFilter -> WearR.string.wear_filter_sort

    WearRoute.AppSearch, WearRoute.AppSearchResults -> R.string.search_apps

    WearRoute.Logs, is WearRoute.LogEntry -> R.string.sulog

    WearRoute.LogSearch, WearRoute.LogSearchResults -> R.string.sulog_search_placeholder

    WearRoute.LogOptions -> R.string.sulog_filter_title

    WearRoute.HomeVersionInfo -> R.string.home_version_info

    WearRoute.HomeStatusInfo -> R.string.home_status_info

    WearRoute.AllowlistBackup -> WearR.string.wear_allowlist_backup

    is WearRoute.Settings -> settingsCategoryTitle(category)

    is WearRoute.Selection -> when (selection) {
        WearSelection.PickerMode -> WearR.string.wear_picker_mode
        WearSelection.LinkMode -> WearR.string.wear_link_mode
        WearSelection.ScreenShape -> WearR.string.wear_screen_shape
        WearSelection.Language -> R.string.settings_language
        WearSelection.SuCompat -> R.string.settings_sucompat
        WearSelection.Palette -> R.string.dynamic_palette_style
        WearSelection.ColorSpec -> R.string.dynamic_color_spec
        WearSelection.TimeDisplay -> WearR.string.wear_time_display
        WearSelection.ToastDisplay -> WearR.string.wear_toast_display
    }

    WearRoute.Color, WearRoute.CustomColor -> R.string.theme_color

    is WearRoute.ColorHex -> WearR.string.wear_color_hex

    WearRoute.Dpi -> WearR.string.wear_display_touch

    WearRoute.Templates, is WearRoute.TemplateEditor -> R.string.manage_app_profile

    WearRoute.TemplateSearch, WearRoute.TemplateSearchResults -> WearR.string.wear_template_search

    WearRoute.SuSFS -> R.string.susfs_config_title

    WearRoute.DynamicManager -> R.string.dynamic_manager_title

    WearRoute.DynamicManagerManual -> R.string.dynamic_manager_manual_config

    WearRoute.DynamicManagerApps, WearRoute.DynamicManagerSearch -> R.string.search_apps

    WearRoute.DynamicManagerSize -> R.string.signature_size

    WearRoute.DynamicManagerHash -> R.string.signature_hash

    WearRoute.Umount -> R.string.umount_path_manager

    WearRoute.UmountSearch, is WearRoute.UmountSearchResults -> WearR.string.wear_search_umount_paths

    WearRoute.AddUmount -> R.string.add_umount_path

    WearRoute.Uninstall, is WearRoute.UninstallFlash -> R.string.settings_uninstall

    WearRoute.KernelInstall, is WearRoute.BootFlash, is WearRoute.KernelFlash -> R.string.install

    WearRoute.LkmInstall -> R.string.Lkm_install_methods

    is WearRoute.Ak3Install -> R.string.GKI_install_methods

    WearRoute.Reboot -> R.string.reboot

    WearRoute.Bugreport -> R.string.send_log

    WearRoute.About -> R.string.about

    WearRoute.Licenses, is WearRoute.LicenseDetail -> R.string.open_source_license

    is WearRoute.Browser -> WearR.string.wear_web_page

    is WearRoute.SubPage -> when (this) {
        WearRoute.ProfileFields -> R.string.profile_custom

        is WearRoute.ProfileField -> field

        is WearRoute.TemplateField -> field

        WearRoute.RepositoryUrl -> R.string.repo_server_url

        WearRoute.RepositoryApi -> R.string.repo_api_type

        WearRoute.RepositoryName -> R.string.repo_display_name

        WearRoute.UmountPath -> R.string.add_umount_path

        WearRoute.UmountFlags -> R.string.umount_flags

        WearRoute.LkmPartition -> R.string.install_select_partition

        WearRoute.LkmKmi -> R.string.select_kmi

        WearRoute.SuSFSStatus -> R.string.susfs_tab_status

        WearRoute.SuSFSCapabilities -> R.string.susfs_status_enabled_features

        is WearRoute.SuSFSSection -> WearSuSFSSection.valueOf(section).title

        is WearRoute.SuSFSAdd -> when (WearSuSFSSection.valueOf(section)) {
            WearSuSFSSection.Path -> WearR.string.wear_susfs_add_path
            WearSuSFSSection.Kstat -> WearR.string.wear_susfs_add_kstat
            WearSuSFSSection.Redirect -> WearR.string.wear_susfs_add_redirect
            WearSuSFSSection.Map -> WearR.string.wear_susfs_add_map
            WearSuSFSSection.Standard -> R.string.susfs_tab_standard
        }

        is WearRoute.SuSFSDetail -> R.string.susfs_entry_detail

        is WearRoute.SuSFSUidFilter -> WearSuSFSUidFilter.valueOf(filter).info.title

        WearRoute.SuSFSUname -> R.string.susfs_standard_uname

        WearRoute.SuSFSSlots -> R.string.susfs_standard_uname_tab_slot_info

        WearRoute.SuSFSCmdline -> R.string.susfs_standard_cmdline_or_bootconfig

        is WearRoute.SuSFSStandardField -> when (field) {
            "release" -> R.string.susfs_standard_uname_release
            "version" -> R.string.susfs_standard_uname_version
            else -> R.string.susfs_standard_cmdline_path
        }

        is WearRoute.SuSFSEntryField -> when (index) {
            0 -> R.string.susfs_entry_path_label
            1 -> R.string.susfs_redirect_redirected_path
            else -> WearSuSFSKstatFields[index - 2]
        }

        is WearRoute.SuSFSEntryChoice -> if (choice == "uid") R.string.susfs_redirect_uid_scheme else R.string.susfs_entry_select_subtype

        WearRoute.OperationStatus -> R.string.install

        WearRoute.OperationLog -> WearR.string.wear_full_log

        WearRoute.FilePicker -> WearR.string.wear_picker_mode

        WearRoute.FileName -> WearR.string.wear_file_name

        WearRoute.WebUI, is WearRoute.WebPrompt -> WearR.string.wear_web_page
    }
}
