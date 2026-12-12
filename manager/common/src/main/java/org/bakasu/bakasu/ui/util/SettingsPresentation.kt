package org.bakasu.bakasu.ui.util

import android.os.Build
import androidx.annotation.StringRes
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.KernelStatus
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState

class SettingPresentation<T>(
    @param:StringRes val title: Int,
    @StringRes summary: Int,
    val value: T,
    val action: (T) -> SettingsUiAction,
    val visible: Boolean = true,
    available: Boolean = true,
    featureStatus: String? = null,
) {
    @get:StringRes
    val summary = when (featureStatus) {
        "unsupported" -> R.string.feature_status_unsupported_summary
        "managed" -> R.string.feature_status_managed_summary
        "forced" -> R.string.feature_status_forced_summary
        else -> summary
    }
    val enabled = visible && available && (featureStatus == null || featureStatus == "supported")
}

class SettingsPresentation(
    state: SettingsUiState,
    status: KernelStatus,
    device: ManagerDevice,
    sdkInt: Int,
) {
    val managerUpdate = SettingPresentation(
        R.string.settings_check_manager_update,
        R.string.settings_check_manager_update_summary,
        state.checkManagerUpdate,
        SettingsUiAction::SetManagerUpdateCheck,
    )
    val betaUpdate = SettingPresentation(
        R.string.settings_check_beta_update,
        R.string.settings_check_beta_update_summary,
        state.checkBetaUpdate,
        SettingsUiAction::SetBetaUpdateCheck,
        visible = state.checkManagerUpdate,
    )
    val moduleUpdate = SettingPresentation(
        R.string.settings_check_module_update,
        R.string.settings_check_module_update_summary,
        state.checkModuleUpdate,
        SettingsUiAction::SetModuleUpdateCheck,
    )
    val suCompat = SettingPresentation(
        R.string.settings_sucompat,
        R.string.settings_sucompat_summary,
        state.suCompatMode,
        SettingsUiAction::SetSuCompatMode,
        visible = status.isFullFeatured,
        featureStatus = state.suStatus,
    )
    val softReboot = SettingPresentation(
        R.string.settings_soft_reboot,
        R.string.settings_soft_reboot_summary,
        status.isLateLoadMode || state.useSoftReboot,
        SettingsUiAction::SetUseSoftReboot,
        visible = status.isFullFeatured && (device == ManagerDevice.MOBILE || !status.isLateLoadMode),
        available = !status.isLateLoadMode,
    )
    val adbRoot = SettingPresentation(
        R.string.settings_adb_root,
        R.string.settings_adb_root_summary,
        state.isAdbRootEnabled,
        SettingsUiAction::SetAdbRoot,
        visible = status.isFullFeatured && (device == ManagerDevice.MOBILE || sdkInt > Build.VERSION_CODES.Q),
        featureStatus = state.adbRootStatus,
    )
    val shellSuAdbOnly = SettingPresentation(
        R.string.settings_shell_su_adb_only,
        R.string.settings_shell_su_adb_only_summary,
        state.isShellSuAdbOnlyEnabled,
        SettingsUiAction::SetShellSuAdbOnly,
        visible = status.isFullFeatured,
        featureStatus = state.shellSuAdbOnlyStatus,
    )
    val kernelUmount = SettingPresentation(
        R.string.settings_kernel_umount,
        R.string.settings_kernel_umount_summary,
        state.isKernelUmountEnabled,
        SettingsUiAction::SetKernelUmount,
        visible = status.isFullFeatured,
        featureStatus = state.kernelUmountStatus,
    )
    val defaultUmountModules = SettingPresentation(
        R.string.settings_umount_modules_default,
        R.string.settings_umount_modules_default_summary,
        state.defaultUmountModules,
        SettingsUiAction::SetDefaultUmountModules,
        visible = status.isFullFeatured,
    )
    val suLog = SettingPresentation(
        R.string.settings_sulog,
        R.string.settings_sulog_summary,
        state.isSuLogEnabled,
        SettingsUiAction::SetSuLog,
        visible = status.isFullFeatured,
        featureStatus = state.sulogStatus,
    )
    val selinuxHide = SettingPresentation(
        R.string.settings_selinux_hide,
        R.string.settings_selinux_hide_summary,
        state.isSelinuxHideEnabled,
        SettingsUiAction::SetSelinuxHide,
        visible = status.isFullFeatured,
        featureStatus = state.selinuxHideStatus,
    )
    val autoJailbreak = SettingPresentation(
        R.string.settings_auto_jailbreak,
        R.string.settings_auto_jailbreak_summary,
        state.autoJailbreakEnabled,
        SettingsUiAction::SetAutoJailbreak,
        visible = status.isFullFeatured && status.isLateLoadMode,
    )
}
