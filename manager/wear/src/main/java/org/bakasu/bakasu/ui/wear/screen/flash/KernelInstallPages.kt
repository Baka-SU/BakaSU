package org.bakasu.bakasu.ui.wear.screen.flash

import android.net.Uri
import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Adb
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
import androidx.compose.ui.platform.LocalContext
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
import kotlin.time.Duration.Companion.milliseconds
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
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.Chip
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.DialogVerticalArrangement
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.FlashStatus
import org.bakasu.bakasu.ui.wear.component.LoadFailureScreen
import org.bakasu.bakasu.ui.wear.component.LogPage
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.dialogContentPadding
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.rememberDialogExit
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.bakasu.bakasu.ui.wear.component.rememberLogSaver
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

private enum class LkmMethod { SELECT_FILE, DIRECT, INACTIVE_SLOT }

@Composable
private fun rememberInstallState(viewModel: InstallViewModel): InstallUiState {
    val state by viewModel.state.collectAsStateWithLifecycle()
    return state
}

@Composable
fun InstallPage(onBack: () -> Unit, onOpen: (Route) -> Unit, onPatchWithoutRoot: () -> Unit) {
    val viewModel = koinViewModel<InstallViewModel>()
    val installState = rememberInstallState(viewModel)
    val installError = installState.error
    val environment = installState.environment
    val active = LocalScreenIsActive.current
    LaunchedEffect(installState, active) {
        if (active && !installState.loading && installError == null && !environment.rootAvailable) onPatchWithoutRoot()
    }
    if (!installState.loading && installError != null) {
        LoadFailureScreen(installError.ifBlank { stringResource(AppR.string.wear_load_failed) }, onBack, onRetry = { viewModel.dispatch(InstallUiAction.Refresh) })
        return
    }
    ScreenList(isLoading = installState.loading || !environment.rootAvailable, onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(R.string.install)) }
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.Lkm_install_methods),
                { onOpen(Route.LkmInstall) },
                icon = Icons.Rounded.Memory,
                description = stringResource(R.string.select_file_tip, environment.defaultPartition),
            )
        }
        if (environment.rootAvailable) {
            item {
                SettingsJumpPageWidget(
                    spec,
                    stringResource(R.string.GKI_install_methods),
                    { onOpen(Route.Ak3Install()) },
                    icon = Icons.Rounded.Upload,
                    description = stringResource(R.string.ak3_select_zip),
                )
            }
        }
    }
}

@Composable
fun LkmInstallPage(onBack: () -> Unit, onOpen: (Route) -> Unit) {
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
    val context = LocalContext.current
    val lkmRejectedText = stringResource(R.string.install_only_support_ko_file)
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.LkmInstall)

    val selectBoot = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            method = LkmMethod.SELECT_FILE
            bootUri = uri.toString()
        }
    }
    val selectLkm = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val accepted = uri.fileName().endsWith(".ko", ignoreCase = true)
            lkmUri = uri.toString().takeIf { accepted }
            lkmRejected = !accepted
            if (!accepted) {
                makeText(context, lkmRejectedText, LENGTH_SHORT).show()
            }
        }
    }
    val methods = buildList {
        add(LkmMethod.SELECT_FILE)
        if (environment.isGki && environment.rootAvailable) {
            add(LkmMethod.DIRECT)
            if (environment.isAbDevice) add(LkmMethod.INACTIVE_SLOT)
        }
    }
    val inactiveSlotDialog = rememberConfirmDialog(
        stringResource(android.R.string.dialog_alert_title),
        stringResource(R.string.install_inactive_slot_warning),
    ) { method = LkmMethod.INACTIVE_SLOT }
    val canSelectPartition = method == LkmMethod.DIRECT || method == LkmMethod.INACTIVE_SLOT
    val suffix = if (method == LkmMethod.INACTIVE_SLOT) environment.inactiveSlotSuffix else environment.activeSlotSuffix
    val shownPartition = partition ?: defaultPartition(environment)
    val ready = !installState.loading && installError == null && method in methods && (method != LkmMethod.SELECT_FILE || bootUri != null)
    fun flash(kmi: String?) = onOpen(
        Route.BootFlash(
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
        LoadFailureScreen(installError.ifBlank { stringResource(AppR.string.wear_load_failed) }, onBack, onRetry = { viewModel.dispatch(InstallUiAction.Refresh) })
        return
    }
    SubNavigation(navigator) { route ->
        when (route) {
            Route.LkmPartition -> {
                ChoicePage(
                    stringResource(R.string.install_select_partition),
                    environment.availablePartitions.map { it to it },
                    shownPartition.orEmpty(),
                    { navigator.back() },
                ) {
                    partition = it
                    navigator.back()
                }
            }

            Route.LkmKmi -> {
                ChoicePage(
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

            else -> ScreenList(
                isLoading = installState.loading,
                onBack = onBack,
                onConfirm = {
                    if (environment.isGki && lkmUri == null && environment.currentKmi.isBlank()) navigator.open(Route.LkmKmi) else flash(null)
                },
                confirmEnabled = ready,
                confirmLabel = stringResource(R.string.install_next),
                confirmIcon = Icons.AutoMirrored.Rounded.ArrowForward,
            ) { spec ->
                item { PageHeader(spec, stringResource(R.string.Lkm_install_methods)) }
                methods.forEach { option ->
                    item(key = option) {
                        RadioButton(
                            selected = method == option,
                            onSelect = {
                                when (option) {
                                    LkmMethod.SELECT_FILE -> selectBoot(arrayOf("application/octet-stream"))
                                    LkmMethod.DIRECT -> method = option
                                    LkmMethod.INACTIVE_SLOT -> inactiveSlotDialog.show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            secondaryLabel = if (option == LkmMethod.SELECT_FILE) {
                                {
                                    AutoMarqueeText(
                                        bootUri?.toUri()?.fileName()
                                            ?: stringResource(R.string.select_file_tip, environment.defaultPartition),
                                        maxLines = 2,
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                AutoMarqueeText(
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
                item { SectionHeader(spec, stringResource(R.string.advanced_options)) }
                if (canSelectPartition && environment.availablePartitions.isNotEmpty()) {
                    item {
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.install_select_partition),
                            { navigator.open(Route.LkmPartition) },
                            icon = Icons.Rounded.AutoFixHigh,
                            description = "$shownPartition ($suffix)",
                        )
                    }
                }
                item {
                    SettingsSwitchWidget(
                        spec,
                        stringResource(R.string.install_upload_lkm_file),
                        lkmUri != null,
                        { if (it) selectLkm(arrayOf("application/octet-stream")) else lkmUri = null },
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
                    SettingsSwitchWidget(
                        spec,
                        stringResource(R.string.allow_shell),
                        allowShell,
                        { allowShell = it },
                        secondaryLabel = stringResource(R.string.allow_shell_summary),
                        icon = Icons.Rounded.Terminal,
                    )
                }
                item {
                    SettingsSwitchWidget(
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
                        SettingsSwitchWidget(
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
fun JailbreakFlashWarningDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val dialog = rememberCustomDialog { dismiss ->
        var countdown by remember { mutableIntStateOf(10) }
        LaunchedEffect(Unit) {
            while (countdown > 0) {
                delay(1000.milliseconds)
                countdown--
            }
        }
        val exit = rememberDialogExit(
            onDismissRequest = {
                dismiss()
                onDismiss()
            },
            onConfirm = {
                dismiss()
                onConfirm()
            },
        )
        AlertDialog(
            verticalArrangement = DialogVerticalArrangement,
            contentPadding = dialogContentPadding(),
            visible = true,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            icon = { DialogIcon(Icons.Rounded.Warning, tint = MaterialTheme.colorScheme.error) },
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
                        exit.confirm()
                    },
                    modifier = Modifier.semantics { if (countdown > 0) disabled() },
                    colors = colors.copy(
                        containerColor = if (countdown == 0) colors.containerColor else colors.disabledContainerColor,
                        contentColor = if (countdown == 0) colors.contentColor else colors.disabledContentColor,
                    ),
                )
            },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = exit.cancel) },
        )
    }
    LaunchedEffect(Unit) { dialog.show() }
}

@Composable
fun Ak3InstallPage(onBack: () -> Unit, onOpen: (Route) -> Unit, initialUri: String? = null) {
    val viewModel = koinViewModel<InstallViewModel>()
    val installState = rememberInstallState(viewModel)
    val installError = installState.error
    val environment = installState.environment
    var zipUri by rememberSaveable { mutableStateOf(initialUri) }
    var slot by rememberSaveable { mutableStateOf<String?>(null) }
    var skipKsud by rememberSaveable { mutableStateOf(false) }
    val selectZip = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) zipUri = uri.toString()
    }
    val activeSlot = environment.activeSlotSuffix.removePrefix("_").takeIf { it == "a" || it == "b" }
    LaunchedEffect(environment.isAbDevice, activeSlot) {
        if (environment.isAbDevice && slot == null) slot = activeSlot
    }
    val ready = !installState.loading && installError == null && environment.rootAvailable && zipUri != null && (!environment.isAbDevice || slot != null)
    if (!installState.loading && installError != null) {
        LoadFailureScreen(installError.ifBlank { stringResource(AppR.string.wear_load_failed) }, onBack, onRetry = { viewModel.dispatch(InstallUiAction.Refresh) })
        return
    }
    ScreenList(
        isLoading = installState.loading,
        onBack = onBack,
        onConfirm = if (environment.rootAvailable) ({ zipUri?.let { onOpen(Route.KernelFlash(it, slot, skipKsud)) } }) else null,
        confirmEnabled = ready,
        confirmLabel = stringResource(R.string.install_next),
        confirmIcon = Icons.AutoMirrored.Rounded.ArrowForward,
    ) { spec ->
        item { PageHeader(spec, stringResource(R.string.GKI_install_methods)) }
        if (!environment.rootAvailable) return@ScreenList
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.horizon_kernel),
                { selectZip(arrayOf("application/zip", "application/octet-stream")) },
                icon = Icons.Rounded.Upload,
                description = zipUri?.toUri()?.fileName() ?: stringResource(R.string.ak3_select_zip),
            )
        }
        if (environment.isAbDevice) {
            item {
                SectionHeader(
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
                        label = { AutoMarqueeText(stringResource(label)) },
                    )
                }
            }
        }
        item { SectionHeader(spec, stringResource(R.string.advanced_options)) }
        item {
            SettingsSwitchWidget(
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
fun KernelFlashPage(uri: String, slot: String?, skipKsud: Boolean, onBack: () -> Unit) {
    val viewModel = koinViewModel<KernelFlashViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val flash = state.flash
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.OperationStatus)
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
        flash.error.isNotEmpty() -> FlashStatus.FAILED
        flash.isCompleted -> FlashStatus.SUCCESS
        else -> FlashStatus.RUNNING
    }
    val logTitle = stringResource(AppR.string.wear_full_log)
    val saveLog = rememberLogSaver("KernelSU_kernel_flash_log") { state.fullLog }
    FeedbackEffect(error?.ifBlank { stringResource(R.string.failed_reboot) }) { error = null }

    SubNavigation(navigator) { route ->
        if (route == Route.OperationLog) {
            LogPage(logTitle, flash.logs, following = status == FlashStatus.RUNNING) { navigator.back() }
            return@SubNavigation
        }

        ScreenList(
            onBack = onBack,
            onConfirm = when (status) {
                FlashStatus.SUCCESS -> ({ viewModel.dispatch(KernelFlashUiAction.Reboot) })
                FlashStatus.FAILED -> onBack
                FlashStatus.RUNNING -> null
            },
            confirmLabel = stringResource(if (status == FlashStatus.FAILED) AppR.string.wear_retry else AppR.string.wear_reboot_device),
            confirmIcon = if (status == FlashStatus.FAILED) Icons.Rounded.Refresh else Icons.Rounded.Check,
        ) { spec ->
            item {
                PageHeader(
                    spec,
                    stringResource(
                        when (status) {
                            FlashStatus.RUNNING -> AppR.string.wear_kernel_flash
                            FlashStatus.SUCCESS -> AppR.string.wear_flash_result
                            FlashStatus.FAILED -> R.string.flash_failed
                        },
                    ),
                )
            }
            item {
                SectionHeader(
                    spec,
                    stringResource(
                        when (status) {
                            FlashStatus.RUNNING -> AppR.string.wear_flash_status
                            FlashStatus.SUCCESS -> AppR.string.wear_complete_status
                            FlashStatus.FAILED -> AppR.string.wear_failed_status
                        },
                    ),
                )
            }
            when (status) {
                FlashStatus.RUNNING -> item {
                    Chip(
                        spec,
                        stringResource(R.string.flashing),
                        secondaryLabel = flash.currentStep.ifBlank { null },
                        icon = Icons.Rounded.Download,
                        onClick = { navigator.open(Route.OperationLog) },
                    )
                }

                FlashStatus.SUCCESS -> {
                    item {
                        Chip(
                            spec,
                            stringResource(R.string.horizon_flash_complete),
                            secondaryLabel = stringResource(AppR.string.wear_kernel_complete_summary),
                            icon = Icons.Rounded.CheckCircle,
                        )
                    }
                    item {
                        ActionButton(
                            spec,
                            Icons.Rounded.Save,
                            stringResource(R.string.save_log),
                            saveLog,
                            secondaryText = stringResource(AppR.string.wear_save_log_summary),
                        )
                    }
                }

                FlashStatus.FAILED -> {
                    item {
                        Chip(
                            spec,
                            stringResource(R.string.flash_failed),
                            secondaryLabel = flash.error,
                            icon = Icons.Rounded.Error,
                        )
                    }
                    item {
                        ActionButton(
                            spec,
                            Icons.AutoMirrored.Rounded.Article,
                            stringResource(AppR.string.wear_check_log),
                            { navigator.open(Route.OperationLog) },
                            secondaryText = stringResource(AppR.string.wear_check_log_summary),
                        )
                    }
                    item {
                        ActionButton(
                            spec,
                            Icons.Rounded.Save,
                            stringResource(R.string.save_log),
                            saveLog,
                            secondaryText = stringResource(AppR.string.wear_save_log_summary),
                        )
                    }
                }
            }
        }
    }
}
