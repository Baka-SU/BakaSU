package org.bakasu.bakasu.ui.wear.screen.main

import android.content.pm.PackageManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.twotone.Error
import androidx.compose.material.icons.twotone.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.BuildConfig
import org.bakasu.bakasu.Natives.KernelPatchImplementation
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.HomeDashboardState
import org.bakasu.bakasu.domain.model.ManagerUpdateChannel
import org.bakasu.bakasu.domain.model.ManagerUpdateInfo
import org.bakasu.bakasu.domain.usecase.IsSoftRebootPreferredUseCase
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.wear.LocalDynamicScheme
import org.bakasu.bakasu.ui.wear.component.Chip
import org.bakasu.bakasu.ui.wear.component.ChipEmphasis
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.DialogVerticalArrangement
import org.bakasu.bakasu.ui.wear.component.NoticeDialog
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.dialogContentPadding
import org.bakasu.bakasu.ui.wear.component.rememberDialogExit
import org.bakasu.bakasu.ui.wear.component.rememberManagerUpdateDialog
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

private data class HomeWarning(
    val title: Int,
    val message: String,
    val isError: Boolean = false,
    val onAction: (() -> Unit)? = null,
)

@Composable
fun HomePage(
    state: HomeDashboardState,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit,
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    onInstall: (() -> Unit)? = null,
    onReboot: (String) -> Unit = {},
    backToTop: Boolean = false,
    hasOperationsPanel: Boolean = false,
) {
    val unknown = stringResource(R.string.unknown)
    val isSoftRebootPreferred = koinInject<IsSoftRebootPreferredUseCase>()
    val status = state.systemStatus
    val info = state.systemInfo
    val seccomp = seccompStatusText(state)
    val managers = managerSignatures(state)
    val warnings = buildList {
        if (!LocalContext.current.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            add(HomeWarning(AppR.string.wear_non_watch_title, stringResource(AppR.string.wear_non_watch_message)))
        }
        if (status.ksuVersion != null && !status.isRootAvailable) {
            add(HomeWarning(AppR.string.wear_warning_root, stringResource(R.string.grant_root_failed), isError = true))
        }
        if (state.showKsudWarning) {
            add(
                HomeWarning(
                    if (status.isLateLoadMode) {
                        R.string.home_late_load_warning
                    } else {
                        R.string.home_ksud_not_loaded_warning
                    },
                    stringResource(
                        R.string.home_ksud_warning_confirm_message,
                        stringResource(
                            if (isSoftRebootPreferred()) {
                                R.string.home_ksud_warning_action_soft_reboot
                            } else {
                                R.string.home_ksud_warning_action_reboot
                            },
                        ),
                    ),
                    isError = true,
                    onAction = { onReboot(if (isSoftRebootPreferred()) "soft_reboot" else "") },
                ),
            )
        }
        if (status.isManager && status.kernelUAPIVersion != status.managerUAPIVersion) {
            val kernelInstall = status.lkmMode == true && (status.kernelUAPIVersion ?: 1) <= status.managerUAPIVersion
            val message = if ((status.kernelUAPIVersion ?: 1) > status.managerUAPIVersion) {
                R.string.require_manager_version
            } else if (status.lkmMode == true) {
                R.string.require_kernel_version
            } else {
                R.string.require_kernel_version_gki
            }
            add(
                HomeWarning(
                    AppR.string.wear_warning_version_mismatch,
                    stringResource(message),
                    isError = true,
                    onAction = onInstall.takeIf { kernelInstall && !status.isLateLoadMode },
                ),
            )
        }
        if (BuildConfig.DEBUG) add(HomeWarning(AppR.string.wear_warning_debug, stringResource(R.string.debug_version_notice)))
        if (BuildConfig.IS_PR_BUILD || status.isPrBuild) {
            add(HomeWarning(AppR.string.wear_warning_pr_build, stringResource(R.string.home_pr_build_warning)))
        }
        if (status.kernelPatchImplementation == KernelPatchImplementation.OFFICIAL) {
            add(HomeWarning(AppR.string.wear_warning_apatch, stringResource(R.string.conflict_with_apatch)))
        }
        if (!status.isOfficialSignature) {
            add(
                HomeWarning(
                    AppR.string.wear_warning_unofficial,
                    stringResource(R.string.unofficial_version_notice, stringResource(R.string.app_name)),
                ),
            )
        }
    }
    var selectedUpdate by remember { mutableStateOf<ManagerUpdateInfo?>(null) }
    val updateDialog = rememberManagerUpdateDialog(selectedUpdate)
    var shownWarning by remember { mutableStateOf<HomeWarning?>(null) }
    val warningDialog = rememberCustomDialog { dismiss ->
        val warning = shownWarning ?: return@rememberCustomDialog
        val action = warning.onAction
        val icon: @Composable () -> Unit = {
            DialogIcon(
                if (warning.isError) Icons.Rounded.Error else Icons.Rounded.Warning,
                tint = if (warning.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        if (action != null) {
            val exit = rememberDialogExit(onDismissRequest = dismiss) {
                dismiss()
                action()
            }
            AlertDialog(
                verticalArrangement = DialogVerticalArrangement,
                contentPadding = dialogContentPadding(),
                visible = true,
                onDismissRequest = exit.cancel,
                modifier = exit.modifier,
                icon = icon,
                title = { Text(stringResource(warning.title)) },
                text = { Text(warning.message) },
                confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = exit.confirm) },
                dismissButton = { AlertDialogDefaults.DismissButton(onClick = exit.cancel) },
            )
        } else {
            NoticeDialog(
                visible = true,
                onDismissRequest = dismiss,
                icon = icon,
                title = { Text(stringResource(warning.title)) },
                text = { Text(warning.message) },
            )
        }
    }
    ScreenList(
        onBack = onBack,
        onOpenPanel = onOpenPanel.takeIf { status.isRootAvailable },
        panelLabel = stringResource(AppR.string.wear_operations),
        hasOperationsPanel = hasOperationsPanel,
        listState = listState,
        backToTop = backToTop,
    ) { spec ->
        item { PageHeader(spec, stringResource(R.string.home)) }
        if (state.isInitialDataLoaded) {
            warnings.forEach { warning ->
                item {
                    WarningBar(spec, warning) {
                        shownWarning = warning
                        warningDialog.show()
                    }
                }
            }
            listOfNotNull(state.stableManagerUpdate, state.betaManagerUpdate).forEach { update ->
                item {
                    val scheme = LocalDynamicScheme.current
                    val inverseSurface = remember(scheme) { Color(scheme.inverseSurface) }
                    val inverseOnSurface = remember(scheme) { Color(scheme.inverseOnSurface) }
                    val stable = update.channel == ManagerUpdateChannel.STABLE
                    SettingsJumpPageWidget(
                        spec = spec,
                        title = stringResource(if (stable) R.string.manager_update_stable else R.string.manager_update_beta),
                        description = stringResource(
                            if (stable) R.string.new_version_available else R.string.beta_version_available,
                            update.versionCode,
                        ),
                        icon = Icons.TwoTone.Info,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = inverseSurface,
                            contentColor = inverseOnSurface,
                            secondaryContentColor = inverseOnSurface,
                            iconColor = inverseOnSurface,
                        ),
                        onClick = {
                            selectedUpdate = update
                            updateDialog.show()
                        },
                    )
                }
            }
            if (state.isBetaManagerUpdateCheckFailed) {
                item {
                    val colors = MaterialTheme.colorScheme
                    val failureMessage = stringResource(R.string.beta_update_check_failed)
                    SettingsJumpPageWidget(
                        spec = spec,
                        title = stringResource(R.string.beta_update_check_failed),
                        icon = Icons.TwoTone.Error,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.errorContainer,
                            contentColor = colors.onErrorContainer,
                            secondaryContentColor = colors.onErrorContainer,
                            iconColor = colors.onErrorContainer,
                        ),
                        onClick = {
                            shownWarning = HomeWarning(R.string.manager_update_beta, failureMessage, isError = true)
                            warningDialog.show()
                        },
                    )
                }
            }
            item {
                val working = status.ksuVersion != null
                Chip(
                    spec,
                    label = stringResource(
                        when {
                            working && status.isSafeMode -> R.string.safe_mode
                            working -> R.string.home_working
                            status.kernelVersion.isGKI() -> R.string.home_not_installed
                            else -> R.string.home_unsupported
                        },
                    ),
                    secondaryLabel = stringResource(
                        when {
                            working -> R.string.home_short_info
                            status.kernelVersion.isGKI() -> R.string.home_click_to_install
                            else -> R.string.home_unsupported_reason
                        },
                        info.superuserCount,
                        info.moduleCount,
                    ),
                    headlineBadges = if (working) {
                        listOfNotNull(
                            stringResource(if (status.lkmMode == true) AppR.string.wear_mode_lkm else AppR.string.wear_mode_builtin),
                            if (status.isLateLoadMode) stringResource(R.string.jailbreak_mode) else null,
                            info.architecture.takeIf { it.isNotBlank() && it != "aarch64" },
                        )
                    } else {
                        emptyList()
                    },
                    marqueeHeadline = true,
                    secondaryLabelStyle = if (working) MaterialTheme.typography.bodyExtraSmall else null,
                    icon = when {
                        working -> Icons.Rounded.TaskAlt
                        status.kernelVersion.isGKI() -> Icons.Rounded.Warning
                        else -> Icons.Rounded.Block
                    },
                    emphasis = if (working) ChipEmphasis.HIGH else ChipEmphasis.ERROR,
                    onClick = onInstall.takeIf { !status.isLateLoadMode && (status.isRootAvailable || status.kernelVersion.isGKI()) },
                )
            }
            item { SectionHeader(spec, stringResource(R.string.home_version_info)) }
            versionInfoItems(spec, state, unknown)
            item { SectionHeader(spec, stringResource(R.string.home_status_info)) }
            statusInfoItems(spec, state, unknown, seccomp, managers)
        }
    }
}

@Composable
fun HomeVersionInfoPage(state: HomeDashboardState, onBack: () -> Unit) {
    val unknown = stringResource(R.string.unknown)
    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(R.string.home_version_info)) }
        versionInfoItems(spec, state, unknown)
    }
}

@Composable
fun HomeStatusInfoPage(state: HomeDashboardState, onBack: () -> Unit) {
    val unknown = stringResource(R.string.unknown)
    val seccomp = seccompStatusText(state)
    val managers = managerSignatures(state)
    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(R.string.home_status_info)) }
        statusInfoItems(spec, state, unknown, seccomp, managers)
    }
}

@Composable
private fun TransformingLazyColumnItemScope.WarningBar(
    spec: TransformationSpec,
    warning: HomeWarning,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SettingsJumpPageWidget(
        spec = spec,
        title = stringResource(warning.title),
        onClick = onClick,
        icon = if (warning.isError) Icons.Rounded.Error else Icons.Rounded.Warning,
        description = stringResource(AppR.string.wear_tap_to_view),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            secondaryContentColor = colors.onErrorContainer,
            iconColor = colors.onErrorContainer,
        ),
    )
}

@Composable
private fun seccompStatusText(state: HomeDashboardState) = stringResource(
    when (state.systemInfo.seccompStatus) {
        -1 -> R.string.seccomp_status_not_supported
        0 -> R.string.seccomp_status_disabled
        1 -> R.string.seccomp_status_strict
        2 -> R.string.seccomp_status_filter
        else -> R.string.seccomp_status_unknown
    },
)

@Composable
private fun managerSignatures(state: HomeDashboardState): String? {
    val list = state.systemInfo.managersList ?: return null
    return list.managers.groupBy { it.signatureIndex }.toSortedMap().map { (index, managers) ->
        val signature = when (index) {
            0 -> stringResource(R.string.app_name)

            255 -> stringResource(R.string.dynamic_managerature)

            else -> if (index >= 1) {
                stringResource(R.string.signature_index, index)
            } else {
                stringResource(R.string.unknown_signature)
            }
        }
        managers.joinToString(", ") { it.uid.toString() } + " ($signature)"
    }.joinToString("\n").ifEmpty { stringResource(R.string.no_active_manager) }
}

private fun TransformingLazyColumnScope.versionInfoItems(spec: TransformationSpec, state: HomeDashboardState, unknown: String) {
    val status = state.systemStatus
    val info = state.systemInfo
    val fields = buildList {
        add(Triple(Icons.Rounded.Watch, R.string.home_device_model, info.deviceModel))
        add(Triple(Icons.Rounded.DeveloperBoard, R.string.home_kernel, info.kernelRelease))
        add(Triple(Icons.Rounded.Android, R.string.home_android_version, info.androidVersion))
        if (status.isManager) add(Triple(Icons.Rounded.Memory, R.string.home_kernel_version, status.ksuFullVersion.orEmpty()))
        add(
            Triple(
                Icons.Rounded.Tag,
                R.string.home_manager_version,
                info.managerVersion.let { (name, code, build) -> "$name ($code/$build)" },
            ),
        )
        if (info.susfsEnabled && info.susfsVersion.isNotEmpty()) {
            add(Triple(Icons.Rounded.Settings, R.string.home_susfs_version, info.susfsVersion))
        }
    }
    fields.forEach { (icon, label, value) ->
        item { Chip(spec, stringResource(label), secondaryLabel = value.ifBlank { unknown }, icon = icon) }
    }
}

private fun TransformingLazyColumnScope.statusInfoItems(
    spec: TransformationSpec,
    state: HomeDashboardState,
    unknown: String,
    seccomp: String,
    managers: String?,
) {
    val status = state.systemStatus
    val info = state.systemInfo
    item {
        Chip(
            spec,
            stringResource(R.string.home_selinux_status),
            secondaryLabel = info.selinuxStatus?.let { stringResource(it.resId) } ?: unknown,
            icon = Icons.Rounded.Security,
        )
    }
    item { Chip(spec, stringResource(R.string.home_seccomp_status), secondaryLabel = seccomp, icon = Icons.Rounded.FilterList) }
    if (managers != null) {
        item { Chip(spec, stringResource(R.string.multi_manager_list), secondaryLabel = managers, icon = Icons.Rounded.Group) }
    }
    val extras = buildList {
        if (status.isFullFeatured) add(Triple(Icons.Rounded.Tune, R.string.home_hook_type, status.hookType))
        if (info.zygiskImplement.isNotEmpty() && info.zygiskImplement != "None") {
            add(Triple(Icons.Rounded.Extension, R.string.home_zygisk_implement, info.zygiskImplement))
        }
        if (info.metaModuleImplement.isNotEmpty() && info.metaModuleImplement != "None") {
            add(Triple(Icons.Rounded.Extension, R.string.home_meta_module_implement, info.metaModuleImplement))
        }
    }
    extras.forEach { (icon, label, value) ->
        item { Chip(spec, stringResource(label), secondaryLabel = value, icon = icon) }
    }
}
