package org.bakasu.bakasu.ui.wear.screen.flash

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.FlashOperation
import org.bakasu.bakasu.domain.usecase.IsLateLoadModeUseCase
import org.bakasu.bakasu.domain.usecase.IsModuleUriAccessibleUseCase
import org.bakasu.bakasu.domain.usecase.TakeModuleUriPermissionUseCase
import org.bakasu.bakasu.ui.viewmodel.FlashUiAction
import org.bakasu.bakasu.ui.viewmodel.FlashUiState
import org.bakasu.bakasu.ui.viewmodel.FlashViewModel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearChip
import org.bakasu.bakasu.ui.wear.component.WearFlashStatus
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLogPage
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.rememberWearLogSaver
import org.bakasu.bakasu.ui.wear.component.toLogLines
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Runs [operation] through [FlashViewModel] and calls [onInstalled] after success. */
@Composable
internal fun WearFlashPage(operation: FlashOperation, onBack: () -> Unit, onInstalled: () -> Unit) {
    val isLateLoadMode = koinInject<IsLateLoadModeUseCase>()
    var flashEnabled by rememberSaveable { mutableStateOf(false) }
    if (operation is FlashOperation.Boot && isLateLoadMode() && !flashEnabled) {
        WearJailbreakFlashWarningDialog(
            onConfirm = { flashEnabled = true },
            onDismiss = onBack,
        )
        return
    }

    val viewModel = koinViewModel<FlashViewModel>()
    val isUriAccessible = koinInject<IsModuleUriAccessibleUseCase>()
    val takeUriPermission = koinInject<TakeModuleUriPermissionUseCase>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var fileError by rememberSaveable { mutableStateOf(false) }
    // Dispatch Start once; repeating it restarts a running operation.
    var started by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (started) return@LaunchedEffect
        started = true
        val uri = (operation as? FlashOperation.Module)?.uri
        val accessible = uri == null || withContext(Dispatchers.IO) {
            runCatching {
                isUriAccessible(uri).also { if (it) takeUriPermission(uri) }
            }.getOrDefault(false)
        }
        if (accessible) {
            viewModel.dispatch(FlashUiAction.Start(operation))
        } else {
            fileError = true
        }
    }
    LaunchedEffect(state.exitCode) { if (state.exitCode == 0) onInstalled() }

    WearFlashPage(operation, state, fileError, onBack) {
        viewModel.dispatch(FlashUiAction.Reboot(allowSoftReboot = operation is FlashOperation.Module))
    }
}

@Composable
internal fun WearFlashPage(operation: FlashOperation, state: FlashUiState, fileError: Boolean, onBack: () -> Unit, onReboot: () -> Unit) {
    val failed = fileError || state.exitCode.let { it != null && it != 0 }
    val status = when {
        failed -> WearFlashStatus.FAILED
        state.exitCode == 0 -> WearFlashStatus.SUCCESS
        else -> WearFlashStatus.RUNNING
    }
    val isModule = operation is FlashOperation.Module
    val showStatusHeading = operation !is FlashOperation.Module && operation !is FlashOperation.Boot
    val lines = remember(state.output) { state.output.toLogLines() }
    val currentStep = lines.lastOrNull { it.isNotBlank() }
    val title = stringResource(
        when {
            operation == FlashOperation.Uninstall -> R.string.settings_uninstall_permanent
            operation == FlashOperation.Restore -> R.string.settings_restore_stock_image
            !isModule -> R.string.install
            status == WearFlashStatus.SUCCESS -> WearR.string.wear_install_complete
            status == WearFlashStatus.FAILED -> WearR.string.wear_install_failed
            else -> WearR.string.wear_install_module
        },
    )
    val logTitle = if (isModule) stringResource(WearR.string.wear_install_log) else title
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.OperationStatus)
    val saveLog = rememberWearLogSaver("KernelSU_install_log") { state.output }

    WearSubNavigation(navigator) { route ->
        if (route == WearRoute.OperationLog) {
            WearLogPage(logTitle, lines, following = status == WearFlashStatus.RUNNING) { navigator.back() }
            return@WearSubNavigation
        }

        WearList(
            onBack = onBack,
            onConfirm = onReboot.takeIf { status == WearFlashStatus.SUCCESS && state.showReboot },
            confirmLabel = stringResource(WearR.string.wear_reboot_device),
        ) { spec ->
            item { WearPageHeader(spec, title) }
            when (status) {
                WearFlashStatus.RUNNING -> {
                    if (showStatusHeading) item { WearSectionHeader(spec, stringResource(WearR.string.wear_install_status)) }
                    item {
                        WearChip(
                            spec,
                            stringResource(if (isModule) WearR.string.wear_installing_module else R.string.flashing),
                            secondaryLabel = currentStep,
                            icon = Icons.Rounded.Download,
                        )
                    }
                    item {
                        WearActionButton(
                            spec,
                            Icons.Rounded.Article,
                            logTitle,
                            { navigator.open(WearRoute.OperationLog) },
                            secondaryText = stringResource(WearR.string.wear_install_log_summary),
                        )
                    }
                }

                WearFlashStatus.SUCCESS -> {
                    if (showStatusHeading) item { WearSectionHeader(spec, stringResource(WearR.string.wear_result)) }
                    item {
                        WearChip(
                            spec,
                            stringResource(R.string.flash_success),
                            secondaryLabel = currentStep,
                            icon = Icons.Rounded.CheckCircle,
                        )
                    }
                    item {
                        WearActionButton(
                            spec,
                            Icons.Rounded.Article,
                            logTitle,
                            { navigator.open(WearRoute.OperationLog) },
                            secondaryText = stringResource(WearR.string.wear_install_log_summary),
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
                    if (showStatusHeading) item { WearSectionHeader(spec, stringResource(WearR.string.wear_result)) }
                    item {
                        WearChip(
                            spec,
                            stringResource(if (fileError) WearR.string.wear_module_file_unreadable else R.string.flash_failed),
                            secondaryLabel = state.exitCode?.takeIf { !fileError }?.let {
                                stringResource(WearR.string.wear_labeled_value, stringResource(R.string.error_code), it.toString())
                            },
                            icon = Icons.Rounded.Error,
                        )
                    }
                    // An unreadable ZIP never reaches the installer, so there is no log to check or save.
                    if (!fileError) {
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
}
