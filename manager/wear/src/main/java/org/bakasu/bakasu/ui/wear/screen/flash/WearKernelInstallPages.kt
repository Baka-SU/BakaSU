package org.bakasu.bakasu.ui.wear.screen.flash

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adb
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.delay
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.InstallEnvironment
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.viewmodel.InstallUiAction
import org.bakasu.bakasu.ui.viewmodel.InstallUiState
import org.bakasu.bakasu.ui.viewmodel.InstallViewModel
import org.bakasu.bakasu.ui.viewmodel.KernelFlashUiAction
import org.bakasu.bakasu.ui.viewmodel.KernelFlashUiEvent
import org.bakasu.bakasu.ui.viewmodel.KernelFlashViewModel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.LocalWearToast
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearChip
import org.bakasu.bakasu.ui.wear.component.WearDialogIcon
import org.bakasu.bakasu.ui.wear.component.WearDialogVerticalArrangement
import org.bakasu.bakasu.ui.wear.component.WearFeedbackEffect
import org.bakasu.bakasu.ui.wear.component.WearFlashStatus
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureScreen
import org.bakasu.bakasu.ui.wear.component.WearLogPage
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.rememberWearLogSaver
import org.bakasu.bakasu.ui.wear.component.settings.WearChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.wearDialogContentPadding
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.viewmodel.koinViewModel

private enum class LkmMethod { SELECT_FILE, DIRECT, INACTIVE_SLOT }

@Composable
internal fun rememberInstallState(viewModel: InstallViewModel): InstallUiState {
    val state by viewModel.state.collectAsStateWithLifecycle()
    return state
}

@Composable
internal fun WearInstallPage(onBack: () -> Unit, onOpen: (WearRoute) -> Unit, onPatchWithoutRoot: () -> Unit) {
    val viewModel = koinViewModel<InstallViewModel>()
    val installState = rememberInstallState(viewModel)
    val installError = installState.error
    val environment = installState.environment
    val active = LocalScreenIsActive.current
    LaunchedEffect(installState, active) {
        if (active && !installState.loading && installError == null && !environment.rootAvailable) onPatchWithoutRoot()
    }
    if (!installState.loading && installError != null) {
        WearLoadFailureScreen(installError.ifBlank { stringResource(WearR.string.wear_load_failed) }, onBack, onRetry = { viewModel.dispatch(InstallUiAction.Refresh) })
        return
    }
    WearList(isLoading = installState.loading || !environment.rootAvailable, onBack = onBack) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.install)) }
        item {
            WearSettingsJumpPageWidget(
                spec,
                stringResource(R.string.Lkm_install_methods),
                { onOpen(WearRoute.LkmInstall) },
                icon = Icons.Rounded.Memory,
                description = stringResource(R.string.select_file_tip, environment.defaultPartition),
            )
        }
        if (environment.rootAvailable) {
            item {
                WearSettingsJumpPageWidget(
                    spec,
                    stringResource(R.string.GKI_install_methods),
                    { onOpen(WearRoute.Ak3Install()) },
                    icon = Icons.Rounded.Upload,
                    description = stringResource(R.string.ak3_select_zip),
                )
            }
        }
    }
}

@Composable
internal fun WearLkmInstallPage(onBack: () -> Unit, onOpen: (WearRoute) -> Unit) {
    val viewModel = koinViewModel<InstallViewModel>()
    val installState = rememberInstallState(viewModel)
    val installError = installState.error
    val environment = installState.environment
    var method by rememberSaveable { mutableStateOf<LkmMethod?>(null) }
    var bootUri by rememberSaveable { mutableStateOf<String?>(null) }
    var lkmUri by rememberSaveable { mutableStateOf<String?>(null) }
    var lkmRejected by rememberSaveable { mutableStateOf(false) }
    var partition by rememberSaveable { mutableStateOf<String?>(null) }
    var allowShell by rememberSaveable { mutableStateOf(false) }
    var enableAdb by rememberSaveable { mutableStateOf(false) }
    var forceBackup by rememberSaveable { mutableStateOf(false) }
    val toast = LocalWearToast.current
    val lkmRejectedText = stringResource(R.string.install_only_support_ko_file)
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.LkmInstall)

    val selectBoot = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            method = LkmMethod.SELECT_FILE
            bootUri = uri.toString()
        }
    }
    val selectLkm = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val accepted = uri.fileName().endsWith(".ko", ignoreCase = true)
            lkmUri = uri.toString().takeIf { accepted }
            lkmRejected = !accepted
            if (!accepted) toast.show(lkmRejectedText)
        }
    }
    val methods = buildList {
        add(LkmMethod.SELECT_FILE)
        if (environment.isGki && environment.rootAvailable) {
            add(LkmMethod.DIRECT)
            if (environment.isAbDevice) add(LkmMethod.INACTIVE_SLOT)
        }
    }
    val inactiveSlotDialog = rememberWearConfirmDialog(
        stringResource(android.R.string.dialog_alert_title),
        stringResource(R.string.install_inactive_slot_warning),
    ) { method = LkmMethod.INACTIVE_SLOT }
    val canSelectPartition = method == LkmMethod.DIRECT || method == LkmMethod.INACTIVE_SLOT
    val suffix = if (method == LkmMethod.INACTIVE_SLOT) environment.inactiveSlotSuffix else environment.activeSlotSuffix
    val shownPartition = partition ?: defaultPartition(environment)
    val ready = !installState.loading && installError == null && method in methods && (method != LkmMethod.SELECT_FILE || bootUri != null)
    fun flash(kmi: String?) = onOpen(
        WearRoute.BootFlash(
            bootUri = if (method == LkmMethod.SELECT_FILE) bootUri else null,
            lkmUri = lkmUri,
            kmi = kmi,
            ota = method == LkmMethod.INACTIVE_SLOT,
            partition = shownPartition,
            allowShell = allowShell,
            enableAdb = enableAdb,
            forceBackup = method == LkmMethod.SELECT_FILE && forceBackup,
        ),
    )

    if (!installState.loading && installError != null) {
        WearLoadFailureScreen(installError.ifBlank { stringResource(WearR.string.wear_load_failed) }, onBack, onRetry = { viewModel.dispatch(InstallUiAction.Refresh) })
        return
    }
    WearSubNavigation(navigator) { route ->
        when (route) {
            WearRoute.LkmPartition -> {
                WearChoicePage(
                    stringResource(R.string.install_select_partition),
                    environment.availablePartitions.map { it to it },
                    shownPartition.orEmpty(),
                    { navigator.back() },
                ) {
                    partition = it
                    navigator.back()
                }
            }

            WearRoute.LkmKmi -> {
                WearChoicePage(
                    stringResource(R.string.select_kmi),
                    environment.supportedKmis.map { it to it },
                    "",
                    { navigator.back() },
                    enabled = ready,
                ) {
                    navigator.back()
                    flash(it)
                }
            }

            else -> WearList(
                isLoading = installState.loading,
                onBack = onBack,
                onConfirm = {
                    if (environment.isGki && lkmUri == null && environment.currentKmi.isBlank()) navigator.open(WearRoute.LkmKmi) else flash(null)
                },
                confirmEnabled = ready,
                confirmLabel = stringResource(R.string.install_next),
                confirmIcon = Icons.Rounded.ArrowForward,
            ) { spec ->
                item { WearPageHeader(spec, stringResource(R.string.Lkm_install_methods)) }
                methods.forEach { option ->
                    item(key = option) {
                        RadioButton(
                            selected = method == option,
                            onSelect = {
                                when (option) {
                                    LkmMethod.SELECT_FILE -> selectBoot.launch(arrayOf("application/octet-stream"))
                                    LkmMethod.DIRECT -> method = option
                                    LkmMethod.INACTIVE_SLOT -> inactiveSlotDialog.show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            secondaryLabel = if (option == LkmMethod.SELECT_FILE) {
                                {
                                    WearAutoMarqueeText(
                                        bootUri?.toUri()?.fileName()
                                            ?: stringResource(R.string.select_file_tip, environment.defaultPartition),
                                        maxLines = 2,
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                WearAutoMarqueeText(
                                    stringResource(
                                        when (option) {
                                            LkmMethod.SELECT_FILE -> R.string.select_file
                                            LkmMethod.DIRECT -> R.string.direct_install
                                            LkmMethod.INACTIVE_SLOT -> R.string.install_inactive_slot
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }
                item { WearSectionHeader(spec, stringResource(R.string.advanced_options)) }
                if (canSelectPartition && environment.availablePartitions.isNotEmpty()) {
                    item {
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.install_select_partition),
                            { navigator.open(WearRoute.LkmPartition) },
                            icon = Icons.Rounded.AutoFixHigh,
                            description = "$shownPartition ($suffix)",
                        )
                    }
                }
                item {
                    WearSettingsSwitchWidget(
                        spec,
                        stringResource(R.string.install_upload_lkm_file),
                        lkmUri != null,
                        { if (it) selectLkm.launch(arrayOf("application/octet-stream")) else lkmUri = null },
                        icon = Icons.Rounded.FileOpen,
                        secondaryLabel = if (lkmRejected) {
                            lkmRejectedText
                        } else {
                            lkmUri?.toUri()?.fileName()
                                ?: stringResource(R.string.install_upload_lkm_file_summary)
                        },
                    )
                }
                item {
                    WearSettingsSwitchWidget(
                        spec,
                        stringResource(R.string.allow_shell),
                        allowShell,
                        { allowShell = it },
                        secondaryLabel = stringResource(R.string.allow_shell_summary),
                        icon = Icons.Rounded.Terminal,
                    )
                }
                item {
                    WearSettingsSwitchWidget(
                        spec,
                        stringResource(R.string.enable_adb),
                        enableAdb,
                        { enableAdb = it },
                        secondaryLabel = stringResource(R.string.enable_adb_summary),
                        icon = Icons.Rounded.Adb,
                    )
                }
                if (method == LkmMethod.SELECT_FILE) {
                    item {
                        WearSettingsSwitchWidget(
                            spec,
                            stringResource(R.string.install_force_backup),
                            forceBackup,
                            { forceBackup = it },
                            secondaryLabel = stringResource(R.string.install_force_backup_summary),
                            icon = Icons.Rounded.Backup,
                        )
                    }
                }
            }
        }
    }
}

private fun defaultPartition(environment: InstallEnvironment): String? = environment.availablePartitions.let { it.getOrNull(it.indexOf(environment.defaultPartition).coerceAtLeast(0)) }

private fun Uri.fileName(): String = lastPathSegment?.substringAfterLast('/') ?: toString()

@Composable
internal fun WearJailbreakFlashWarningDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val dialog = rememberCustomDialog { dismiss ->
        var countdown by remember { mutableIntStateOf(10) }
        LaunchedEffect(Unit) {
            while (countdown > 0) {
                delay(1000)
                countdown--
            }
        }
        AlertDialog(
            verticalArrangement = WearDialogVerticalArrangement,
            contentPadding = wearDialogContentPadding(),
            visible = true,
            onDismissRequest = {
                dismiss()
                onDismiss()
            },
            icon = { WearDialogIcon(Icons.Rounded.Warning, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(android.R.string.dialog_alert_title)) },
            text = {
                Text(
                    stringResource(R.string.jailbreak_flash_warning) + "\n\n" +
                        if (countdown > 0) stringResource(R.string.jailbreak_flash_warning_countdown, countdown) else stringResource(R.string.install_next),
                )
            },
            confirmButton = {
                val colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
                AlertDialogDefaults.ConfirmButton(
                    onClick = {
                        if (countdown > 0) return@ConfirmButton
                        dismiss()
                        onConfirm()
                    },
                    modifier = Modifier.semantics { if (countdown > 0) disabled() },
                    colors = colors.copy(
                        containerColor = if (countdown == 0) colors.containerColor else colors.disabledContainerColor,
                        contentColor = if (countdown == 0) colors.contentColor else colors.disabledContentColor,
                    ),
                )
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(
                    onClick = {
                        dismiss()
                        onDismiss()
                    },
                )
            },
        )
    }
    LaunchedEffect(Unit) { dialog.show() }
}

@Composable
internal fun WearAk3InstallPage(onBack: () -> Unit, onOpen: (WearRoute) -> Unit, initialUri: String? = null) {
    val viewModel = koinViewModel<InstallViewModel>()
    val installState = rememberInstallState(viewModel)
    val installError = installState.error
    val environment = installState.environment
    var zipUri by rememberSaveable { mutableStateOf(initialUri) }
    var slot by rememberSaveable { mutableStateOf<String?>(null) }
    var skipKsud by rememberSaveable { mutableStateOf(false) }
    val selectZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) zipUri = uri.toString()
    }
    val activeSlot = environment.activeSlotSuffix.removePrefix("_").takeIf { it == "a" || it == "b" }
    LaunchedEffect(environment.isAbDevice, activeSlot) {
        if (environment.isAbDevice && slot == null) slot = activeSlot
    }
    val ready = !installState.loading && installError == null && environment.rootAvailable && zipUri != null && (!environment.isAbDevice || slot != null)
    if (!installState.loading && installError != null) {
        WearLoadFailureScreen(installError.ifBlank { stringResource(WearR.string.wear_load_failed) }, onBack, onRetry = { viewModel.dispatch(InstallUiAction.Refresh) })
        return
    }
    WearList(
        isLoading = installState.loading,
        onBack = onBack,
        onConfirm = if (environment.rootAvailable) ({ zipUri?.let { onOpen(WearRoute.KernelFlash(it, slot, skipKsud)) } }) else null,
        confirmEnabled = ready,
        confirmLabel = stringResource(R.string.install_next),
        confirmIcon = Icons.Rounded.ArrowForward,
    ) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.GKI_install_methods)) }
        if (!environment.rootAvailable) return@WearList
        item {
            WearSettingsJumpPageWidget(
                spec,
                stringResource(R.string.horizon_kernel),
                { selectZip.launch(arrayOf("application/zip", "application/octet-stream")) },
                icon = Icons.Rounded.Upload,
                description = zipUri?.toUri()?.fileName() ?: stringResource(R.string.ak3_select_zip),
            )
        }
        if (environment.isAbDevice) {
            item {
                WearSectionHeader(
                    spec,
                    stringResource(
                        R.string.selected_slot,
                        stringResource(if (slot == "b") R.string.slot_b else R.string.slot_a),
                    ),
                )
            }
            listOf("a" to R.string.slot_a, "b" to R.string.slot_b).forEach { (option, label) ->
                item(key = "slot-$option") {
                    RadioButton(
                        selected = slot == option,
                        onSelect = { slot = option },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        label = { WearAutoMarqueeText(stringResource(label)) },
                    )
                }
            }
        }
        item { WearSectionHeader(spec, stringResource(R.string.advanced_options)) }
        item {
            WearSettingsSwitchWidget(
                spec,
                stringResource(R.string.skip_ksud),
                skipKsud,
                { skipKsud = it },
                secondaryLabel = stringResource(R.string.skip_ksud_summary),
                icon = Icons.Rounded.SkipNext,
            )
        }
    }
}

@Composable
internal fun WearKernelFlashPage(uri: String, slot: String?, skipKsud: Boolean, onBack: () -> Unit) {
    val viewModel = koinViewModel<KernelFlashViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val flash = state.flash
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.OperationStatus)
    // Dispatch Start once to avoid restarting the flash.
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            viewModel.dispatch(KernelFlashUiAction.Start(uri, slot, skipKsud))
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> if (event is KernelFlashUiEvent.Error) error = event.message }
    }
    LaunchedEffect(flash.isCompleted, state.autoExit) {
        if (state.requestUri == uri && state.selectedSlot == slot && flash.isCompleted && state.autoExit) {
            viewModel.dispatch(KernelFlashUiAction.ConsumeAutoExit)
            onBack()
        }
    }
    val status = when {
        flash.error.isNotEmpty() -> WearFlashStatus.FAILED
        flash.isCompleted -> WearFlashStatus.SUCCESS
        else -> WearFlashStatus.RUNNING
    }
    val logTitle = stringResource(WearR.string.wear_full_log)
    val saveLog = rememberWearLogSaver("KernelSU_kernel_flash_log") { state.fullLog }
    WearFeedbackEffect(error?.ifBlank { stringResource(R.string.failed_reboot) }) { error = null }

    WearSubNavigation(navigator) { route ->
        if (route == WearRoute.OperationLog) {
            WearLogPage(logTitle, flash.logs, following = status == WearFlashStatus.RUNNING) { navigator.back() }
            return@WearSubNavigation
        }

        WearList(
            onBack = onBack,
            onConfirm = when (status) {
                WearFlashStatus.SUCCESS -> ({ viewModel.dispatch(KernelFlashUiAction.Reboot) })

                // Retry returns to the install options to choose the method and file again.
                WearFlashStatus.FAILED -> onBack

                WearFlashStatus.RUNNING -> null
            },
            confirmLabel = stringResource(if (status == WearFlashStatus.FAILED) WearR.string.wear_retry else WearR.string.wear_reboot_device),
            confirmIcon = if (status == WearFlashStatus.FAILED) Icons.Rounded.Refresh else Icons.Rounded.Check,
        ) { spec ->
            item {
                WearPageHeader(
                    spec,
                    stringResource(
                        when (status) {
                            WearFlashStatus.RUNNING -> WearR.string.wear_kernel_flash
                            WearFlashStatus.SUCCESS -> WearR.string.wear_flash_result
                            WearFlashStatus.FAILED -> R.string.flash_failed
                        },
                    ),
                )
            }
            item {
                WearSectionHeader(
                    spec,
                    stringResource(
                        when (status) {
                            WearFlashStatus.RUNNING -> WearR.string.wear_flash_status
                            WearFlashStatus.SUCCESS -> WearR.string.wear_complete_status
                            WearFlashStatus.FAILED -> WearR.string.wear_failed_status
                        },
                    ),
                )
            }
            when (status) {
                WearFlashStatus.RUNNING -> item {
                    WearChip(
                        spec,
                        stringResource(R.string.flashing),
                        secondaryLabel = flash.currentStep.ifBlank { null },
                        icon = Icons.Rounded.Download,
                        onClick = { navigator.open(WearRoute.OperationLog) },
                    )
                }

                WearFlashStatus.SUCCESS -> {
                    item {
                        WearChip(
                            spec,
                            stringResource(R.string.horizon_flash_complete),
                            secondaryLabel = stringResource(WearR.string.wear_kernel_complete_summary),
                            icon = Icons.Rounded.CheckCircle,
                        )
                    }
                    item {
                        WearActionButton(
                            spec,
                            Icons.Rounded.Save,
                            stringResource(R.string.save_log),
                            saveLog,
                            secondaryText = stringResource(WearR.string.wear_save_log_summary),
                        )
                    }
                }

                WearFlashStatus.FAILED -> {
                    item {
                        WearChip(
                            spec,
                            stringResource(R.string.flash_failed),
                            secondaryLabel = flash.error,
                            icon = Icons.Rounded.Error,
                        )
                    }
                    item {
                        WearActionButton(
                            spec,
                            Icons.Rounded.Article,
                            stringResource(WearR.string.wear_check_log),
                            { navigator.open(WearRoute.OperationLog) },
                            secondaryText = stringResource(WearR.string.wear_check_log_summary),
                        )
                    }
                    item {
                        WearActionButton(
                            spec,
                            Icons.Rounded.Save,
                            stringResource(R.string.save_log),
                            saveLog,
                            secondaryText = stringResource(WearR.string.wear_save_log_summary),
                        )
                    }
                }
            }
        }
    }
}
