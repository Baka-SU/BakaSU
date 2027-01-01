package org.bakasu.bakasu.ui.screen.main

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.Article
import androidx.compose.material.icons.twotone.Adb
import androidx.compose.material.icons.twotone.Bluetooth
import androidx.compose.material.icons.twotone.BugReport
import androidx.compose.material.icons.twotone.Delete
import androidx.compose.material.icons.twotone.ElectricalServices
import androidx.compose.material.icons.twotone.Extension
import androidx.compose.material.icons.twotone.Fence
import androidx.compose.material.icons.twotone.FolderDelete
import androidx.compose.material.icons.twotone.FolderOff
import androidx.compose.material.icons.twotone.Info
import androidx.compose.material.icons.twotone.Lan
import androidx.compose.material.icons.twotone.Policy
import androidx.compose.material.icons.twotone.RemoveCircle
import androidx.compose.material.icons.twotone.RemoveModerator
import androidx.compose.material.icons.twotone.RestartAlt
import androidx.compose.material.icons.twotone.Save
import androidx.compose.material.icons.twotone.Science
import androidx.compose.material.icons.twotone.Security
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.material.icons.twotone.Share
import androidx.compose.material.icons.twotone.Update
import androidx.compose.material.icons.twotone.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.BuildConfig
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ProxyConfig
import org.bakasu.bakasu.domain.model.ProxyType
import org.bakasu.bakasu.domain.usecase.GenerateBugreportUseCase
import org.bakasu.bakasu.ui.component.ActionsTokenDialog
import org.bakasu.bakasu.ui.component.AppTopAppBar
import org.bakasu.bakasu.ui.component.ConfirmResult
import org.bakasu.bakasu.ui.component.DialogHandle
import org.bakasu.bakasu.ui.component.SwipeableSnackbarHost
import org.bakasu.bakasu.ui.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.component.rememberLoadingDialog
import org.bakasu.bakasu.ui.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.component.settings.SettingsBaseWidget
import org.bakasu.bakasu.ui.component.settings.SettingsChooseWidget
import org.bakasu.bakasu.ui.component.settings.SettingsDropdownWidget
import org.bakasu.bakasu.ui.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.navigation.LocalNavigator
import org.bakasu.bakasu.ui.navigation.Route
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.ThemeConfig
import org.bakasu.bakasu.ui.theme.blurEffect
import org.bakasu.bakasu.ui.theme.blurSource
import org.bakasu.bakasu.ui.util.LocalBackgroundBlurProvided
import org.bakasu.bakasu.ui.util.LocalSelectedPage
import org.bakasu.bakasu.ui.util.LocalSnackbarHost
import org.bakasu.bakasu.ui.util.ProxyForm
import org.bakasu.bakasu.ui.util.adaptiveScaffoldWindowInsets
import org.bakasu.bakasu.ui.util.showReplacingSnackbar
import org.bakasu.bakasu.ui.viewmodel.GitHubLoginViewModel
import org.bakasu.bakasu.ui.viewmodel.HomeViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * @author ShirkNeko
 * @date 2025/9/29.
 */

private val SPACING_MEDIUM = 8.dp
private val SPACING_LARGE = 16.dp

@Composable
fun SettingsPage(bottomPadding: Dp) {
    val navigator = LocalNavigator.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val snackBarHost = LocalSnackbarHost.current
    val settingsViewModel = koinViewModel<SettingsViewModel>()
    val homeViewModel = koinViewModel<HomeViewModel>()
    val generateBugreport = koinInject<GenerateBugreportUseCase>()
    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val proxyDialog = rememberProxyDialog(uiState.proxy) {
        settingsViewModel.dispatch(SettingsUiAction.SetProxy(it))
    }
    val actionsLogin = koinViewModel<GitHubLoginViewModel>()
    val actionsLoginState by actionsLogin.state.collectAsStateWithLifecycle()
    if (actionsLoginState.open) ActionsTokenDialog(actionsLogin)

    LaunchedEffect(Unit) {
        settingsViewModel.dispatch(SettingsUiAction.LoadFeatureSettings)
    }

    Scaffold(
        topBar = {
            TopBar(scrollBehavior = scrollBehavior)
        },
        snackbarHost = {
            SwipeableSnackbarHost(
                modifier = Modifier.padding(bottom = bottomPadding),
                hostState = snackBarHost,
            )
        },
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val loadingDialog = rememberLoadingDialog()
        var showBottomsheet by remember { mutableStateOf(false) }
        val logSaved = stringResource(R.string.log_saved)
        val operationFailed = stringResource(R.string.operation_failed)
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val exportBugreportLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/gzip"),
        ) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch(Dispatchers.IO) {
                loadingDialog.show()
                val message = try {
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: error("Failed to open output stream for $uri")
                    output.use { out ->
                        generateBugreport().inputStream().use { input ->
                            input.copyTo(out)
                        }
                    }
                    logSaved
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.message?.let { "$operationFailed: $it" } ?: operationFailed
                } finally {
                    loadingDialog.hide()
                }
                snackBarHost.showReplacingSnackbar(message)
            }
        }

        LazyColumn(
            modifier =
                Modifier
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .blurSource(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 5.dp,
                start = 0.dp,
                end = 0.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomPadding + 15.dp,
            ),
        ) {
            item {
                SegmentedColumn(title = stringResource(R.string.actions_mode), content = {
                    item {
                        SettingsBaseWidget(
                            icon = Icons.TwoTone.Security,
                            title = stringResource(R.string.actions_token_title),
                            description = stringResource(R.string.actions_token_description),
                            onClick = { actionsLogin.open() },
                        )
                    }
                })
            }
            if (homeState.systemStatus.isFullFeatured) {
                item {
                    val modeItems = listOf(
                        stringResource(id = R.string.settings_mode_default),
                        stringResource(id = R.string.settings_mode_disable_until_reboot),
                        stringResource(id = R.string.settings_mode_disable_always),
                    )

                    SegmentedColumn(title = stringResource(R.string.settings_group_kernel_features)) {
                        item {
                            val suSummary = when (uiState.suStatus) {
                                "unsupported" -> stringResource(id = R.string.feature_status_unsupported_summary)
                                "managed" -> stringResource(id = R.string.feature_status_managed_summary)
                                "forced" -> stringResource(id = R.string.feature_status_forced_summary)
                                else -> stringResource(id = R.string.settings_sucompat_summary)
                            }
                            SettingsChooseWidget(
                                icon = Icons.TwoTone.RemoveModerator,
                                title = stringResource(id = R.string.settings_sucompat),
                                description = suSummary,
                                items = modeItems,
                                enabled = uiState.suStatus == "supported",
                                selectedIndex = uiState.suCompatMode,
                                onSelectedIndexChange = { index ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetSuCompatMode(
                                            index,
                                        ),
                                    )
                                },
                            )
                        }

                        item {
                            val adbRootSummary = when (uiState.adbRootStatus) {
                                "unsupported" -> stringResource(id = R.string.feature_status_unsupported_summary)
                                "managed" -> stringResource(id = R.string.feature_status_managed_summary)
                                "forced" -> stringResource(id = R.string.feature_status_forced_summary)
                                else -> stringResource(id = R.string.settings_adb_root_summary)
                            }

                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.Adb,
                                title = stringResource(id = R.string.settings_adb_root),
                                description = adbRootSummary,
                                checked = uiState.isAdbRootEnabled,
                                enabled = uiState.adbRootStatus == "supported",
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetAdbRoot(
                                            enabled,
                                        ),
                                    )
                                },
                            )
                        }

                        item {
                            val shellSuAdbOnlySummary = when (uiState.shellSuAdbOnlyStatus) {
                                "unsupported" -> stringResource(id = R.string.feature_status_unsupported_summary)
                                "managed" -> stringResource(id = R.string.feature_status_managed_summary)
                                "forced" -> stringResource(id = R.string.feature_status_forced_summary)
                                else -> stringResource(id = R.string.settings_shell_su_adb_only_summary)
                            }
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.VerifiedUser,
                                title = stringResource(id = R.string.settings_shell_su_adb_only),
                                description = shellSuAdbOnlySummary,
                                enabled = uiState.shellSuAdbOnlyStatus == "supported",
                                checked = uiState.isShellSuAdbOnlyEnabled,
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(SettingsUiAction.SetShellSuAdbOnly(enabled))
                                },
                            )
                        }

                        item {
                            val sulogSummary = when (uiState.sulogStatus) {
                                "unsupported" -> stringResource(id = R.string.feature_status_unsupported_summary)
                                "managed" -> stringResource(id = R.string.feature_status_managed_summary)
                                "forced" -> stringResource(id = R.string.feature_status_forced_summary)
                                else -> stringResource(id = R.string.settings_sulog_summary)
                            }
                            SettingsSwitchWidget(
                                icon = Icons.AutoMirrored.TwoTone.Article,
                                title = stringResource(id = R.string.settings_sulog),
                                description = sulogSummary,
                                enabled = uiState.sulogStatus == "supported",
                                checked = uiState.isSuLogEnabled,
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(SettingsUiAction.SetSuLog(enabled))
                                },
                            )
                        }

                        item {
                            val selinuxHideSummary = when (uiState.selinuxHideStatus) {
                                "unsupported" -> stringResource(id = R.string.feature_status_unsupported_summary)
                                "managed" -> stringResource(id = R.string.feature_status_managed_summary)
                                "forced" -> stringResource(id = R.string.feature_status_forced_summary)
                                else -> stringResource(id = R.string.settings_selinux_hide_summary)
                            }
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.Policy,
                                title = stringResource(id = R.string.settings_selinux_hide),
                                description = selinuxHideSummary,
                                enabled = uiState.selinuxHideStatus == "supported",
                                checked = uiState.isSelinuxHideEnabled,
                                onCheckedChange = { checked ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetSelinuxHide(
                                            checked,
                                        ),
                                    )
                                },
                            )
                        }

                        expandableItem(
                            expanded = uiState.isKernelUmountEnabled,
                            topContent = {
                                val umountSummary = when (uiState.kernelUmountStatus) {
                                    "unsupported" -> stringResource(id = R.string.feature_status_unsupported_summary)
                                    "managed" -> stringResource(id = R.string.feature_status_managed_summary)
                                    "forced" -> stringResource(id = R.string.feature_status_forced_summary)
                                    else -> stringResource(id = R.string.settings_kernel_umount_summary)
                                }
                                SettingsSwitchWidget(
                                    icon = Icons.TwoTone.RemoveCircle,
                                    title = stringResource(id = R.string.settings_kernel_umount),
                                    description = umountSummary,
                                    enabled = uiState.kernelUmountStatus == "supported",
                                    checked = uiState.isKernelUmountEnabled,
                                    onCheckedChange = { enabled ->
                                        settingsViewModel.dispatch(
                                            SettingsUiAction.SetKernelUmount(
                                                enabled,
                                            ),
                                        )
                                    },
                                )
                            },
                        ) {
                            item(topPadding = 1.dp) {
                                SettingsJumpPageWidget(
                                    icon = Icons.TwoTone.FolderOff,
                                    title = stringResource(R.string.umount_path_manager),
                                    description = stringResource(R.string.umount_path_manager_summary),
                                    onClick = {
                                        navigator.push(Route.UmountManager)
                                    },
                                )
                            }
                        }
                    }
                }

                item {
                    SegmentedColumn(title = stringResource(R.string.settings_group_configuration)) {
                        item {
                            SettingsJumpPageWidget(
                                icon = Icons.TwoTone.Fence,
                                title = stringResource(R.string.settings_profile_template),
                                description = stringResource(R.string.settings_profile_template_summary),
                                onClick = {
                                    navigator.push(Route.AppProfileTemplate)
                                },
                            )
                        }

                        item {
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.FolderDelete,
                                title = stringResource(id = R.string.settings_umount_modules_default),
                                description = stringResource(id = R.string.settings_umount_modules_default_summary),
                                checked = uiState.defaultUmountModules,
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetDefaultUmountModules(
                                            enabled,
                                        ),
                                    )
                                },
                            )
                        }

                        item {
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.RestartAlt,
                                title = stringResource(id = R.string.settings_soft_reboot),
                                description = stringResource(id = R.string.settings_soft_reboot_summary),
                                enabled = homeState.systemStatus.isFullFeatured &&
                                    !homeState.systemStatus.isLateLoadMode,
                                checked = homeState.systemStatus.isLateLoadMode || uiState.useSoftReboot,
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetUseSoftReboot(
                                            enabled,
                                        ),
                                    )
                                },
                            )
                        }

                        item(
                            visible = homeState.systemStatus.isLateLoadMode,
                        ) {
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.ElectricalServices,
                                title = stringResource(id = R.string.settings_auto_jailbreak),
                                description = stringResource(R.string.settings_auto_jailbreak_summary, stringResource(R.string.magica_name)),
                                checked = uiState.autoJailbreakEnabled,
                                onCheckedChange = { value ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetAutoJailbreak(
                                            value,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            item {
                SegmentedColumn(title = stringResource(R.string.settings_group_manager)) {
                    item {
                        SettingsJumpPageWidget(
                            icon = Icons.TwoTone.Settings,
                            title = stringResource(R.string.theme_settings),
                            description = stringResource(R.string.theme_settings),
                            onClick = {
                                navigator.push(Route.ThemeSettings)
                            },
                        )
                    }

                    item {
                        SettingsJumpPageWidget(
                            icon = Icons.TwoTone.Bluetooth,
                            title = stringResource(R.string.wear_bridge_phone_title),
                            description = stringResource(R.string.wear_bridge_summary),
                            onClick = {
                                navigator.push(Route.WearBridgeSettings)
                            },
                        )
                    }

                    item(visible = homeState.systemStatus.isFullFeatured && homeState.systemStatus.isDynamicManagerSupported) {
                        SettingsJumpPageWidget(
                            icon = Icons.TwoTone.Security,
                            title = stringResource(R.string.dynamic_manager_title),
                            description = stringResource(R.string.dynamic_manager_settings_summary),
                            onClick = {
                                navigator.push(Route.DynamicManager)
                            },
                        )
                    }
                }
            }

            item {
                SegmentedColumn(title = stringResource(R.string.settings_group_network)) {
                    expandableItem(
                        expanded = uiState.checkManagerUpdate,
                        topContent = {
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.Update,
                                title = stringResource(R.string.settings_check_manager_update),
                                description = stringResource(R.string.settings_check_manager_update_summary),
                                checked = uiState.checkManagerUpdate,
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetManagerUpdateCheck(
                                            enabled,
                                        ),
                                    )
                                },
                            )
                        },
                    ) {
                        item(
                            topPadding = 1.dp,
                        ) {
                            SettingsSwitchWidget(
                                icon = Icons.TwoTone.Science,
                                title = stringResource(R.string.settings_check_beta_update),
                                description = stringResource(R.string.settings_check_beta_update_summary),
                                checked = uiState.checkBetaUpdate,
                                onCheckedChange = { enabled ->
                                    settingsViewModel.dispatch(
                                        SettingsUiAction.SetBetaUpdateCheck(
                                            enabled,
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    item {
                        SettingsSwitchWidget(
                            icon = Icons.TwoTone.Extension,
                            title = stringResource(R.string.settings_check_module_update),
                            description = stringResource(R.string.settings_check_module_update_summary),
                            checked = uiState.checkModuleUpdate,
                            onCheckedChange = { enabled ->
                                settingsViewModel.dispatch(
                                    SettingsUiAction.SetModuleUpdateCheck(
                                        enabled,
                                    ),
                                )
                            },
                        )
                    }

                    item {
                        SettingsJumpPageWidget(
                            icon = Icons.TwoTone.Lan,
                            title = stringResource(R.string.settings_set_proxy),
                            description = stringResource(R.string.proxy_summary),
                            onClick = { proxyDialog.show() },
                        )
                    }
                }
            }

            item {
                SegmentedColumn(title = stringResource(R.string.settings_group_miscellaneous)) {
                    item {
                        SettingsBaseWidget(
                            icon = Icons.TwoTone.BugReport,
                            title = stringResource(R.string.send_log),
                            onClick = {
                                showBottomsheet = true
                            },
                        )
                    }

                    item {
                        SettingsJumpPageWidget(
                            icon = Icons.TwoTone.Info,
                            title = stringResource(R.string.about),
                            onClick = {
                                navigator.push(Route.About)
                            },
                        )
                    }

                    item(visible = homeState.systemStatus.lkmMode == true && !homeState.systemStatus.isLateLoadMode) {
                        UninstallItem {
                            loadingDialog.withLoading(it)
                        }
                    }
                }
            }
        }

        if (showBottomsheet) {
            val sendLog = stringResource(R.string.send_log)
            LogBottomSheet(
                onDismiss = { showBottomsheet = false },
                onSaveLog = {
                    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm")
                    val current = LocalDateTime.now().format(formatter)
                    exportBugreportLauncher.launch("KernelSU_bugreport_$current.tar.gz")
                    showBottomsheet = false
                },
                onShareLog = {
                    scope.launch {
                        val bugreport = loadingDialog.withLoading {
                            withContext(Dispatchers.IO) {
                                generateBugreport()
                            }
                        }

                        val uri = FileProvider.getUriForFile(
                            context,
                            "${BuildConfig.APPLICATION_ID}.fileprovider",
                            bugreport,
                        )

                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_STREAM, uri)
                            setDataAndType(uri, "application/gzip")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }

                        context.startActivity(
                            Intent.createChooser(
                                shareIntent,
                                sendLog,
                            ),
                        )

                        showBottomsheet = false
                    }
                },
            )
        }
    }
}

@Composable
private fun rememberProxyDialog(initial: ProxyConfig, onSave: (ProxyConfig) -> Unit): DialogHandle = rememberCustomDialog { dismiss ->
    var type by rememberSaveable { mutableStateOf(initial.type) }
    val host = rememberTextFieldState(initial.host)
    val port = rememberTextFieldState(initial.port.takeIf { it > 0 }?.toString().orEmpty())
    var authenticate by rememberSaveable { mutableStateOf(initial.hasCredentials) }
    val username = remember { TextFieldState() }
    val password = remember { TextFieldState() }
    val form = ProxyForm(initial, type, host.text.toString(), port.text.toString(), authenticate, username.text.toString(), password.text.toString())
    val labels = ProxyType.entries.map { stringResource(it.label) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.settings_set_proxy)) },
        text = {
            CompositionLocalProvider(LocalBackgroundBlurProvided provides true) {
                SegmentedColumn(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    item {
                        SettingsDropdownWidget(
                            title = stringResource(R.string.proxy_type),
                            description = labels[type.ordinal],
                            iconPlaceholder = false,
                            renderBackgroundBlur = false,
                            choice = type.ordinal,
                            data = labels,
                            onChoiceChange = { type = ProxyType.entries[it] },
                        )
                    }
                    item(visible = type != ProxyType.SYSTEM) {
                        SettingsTextFieldWidget(
                            state = host,
                            title = stringResource(R.string.proxy_host),
                            error = form.hostError?.let { stringResource(it) }.orEmpty(),
                            renderBackgroundBlur = false,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        )
                    }
                    item(visible = type != ProxyType.SYSTEM) {
                        SettingsTextFieldWidget(
                            state = port,
                            title = stringResource(R.string.proxy_port),
                            error = form.portError?.let { stringResource(it) }.orEmpty(),
                            renderBackgroundBlur = false,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                    item(visible = type != ProxyType.SYSTEM) {
                        SettingsSwitchWidget(
                            title = stringResource(R.string.proxy_authentication),
                            description = form.credentialHint?.let { stringResource(it) },
                            iconPlaceholder = false,
                            checked = authenticate,
                            onCheckedChange = { authenticate = it },
                        )
                    }
                    item(visible = form.showCredentials) {
                        SettingsTextFieldWidget(
                            state = username,
                            title = stringResource(R.string.proxy_username),
                            error = form.usernameError?.let { stringResource(it) }.orEmpty(),
                            renderBackgroundBlur = false,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        )
                    }
                    item(visible = form.showCredentials) {
                        SettingsTextFieldWidget(
                            state = password,
                            title = stringResource(R.string.proxy_password),
                            error = form.passwordError?.let { stringResource(it) }.orEmpty(),
                            renderBackgroundBlur = false,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        )
                    }
                }
            }
        },
        confirmButton = {
            FilledTonalButton(
                enabled = form.config != null,
                onClick = {
                    form.config?.let(onSave)
                    dismiss()
                },
            ) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogBottomSheet(
    onDismiss: () -> Unit,
    onSaveLog: () -> Unit,
    onShareLog: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SPACING_LARGE),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            LogActionButton(
                icon = Icons.TwoTone.Save,
                text = stringResource(R.string.save_log),
                onClick = onSaveLog,
            )

            LogActionButton(
                icon = Icons.TwoTone.Share,
                text = stringResource(R.string.send_log),
                onClick = onShareLog,
            )
        }
        Spacer(modifier = Modifier.height(SPACING_LARGE))
    }
}

@Composable
fun LogActionButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(SPACING_MEDIUM),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(modifier = Modifier.height(SPACING_MEDIUM))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun UninstallItem(
    withLoading: suspend (suspend () -> Unit) -> Unit,
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uninstallConfirmDialog = rememberConfirmDialog()
    val showTodo = {
        Toast.makeText(context, "TODO", Toast.LENGTH_SHORT).show()
    }
    val options = remember {
        listOf(
            UninstallType.PERMANENT,
            UninstallType.RESTORE_STOCK_IMAGE,
        )
    }

    SettingsChooseWidget(
        icon = Icons.TwoTone.Delete,
        title = stringResource(id = R.string.settings_uninstall),
        contentColor = MaterialTheme.colorScheme.error,
        items = options.map { stringResource(it.title) },
        itemDescriptions = options.map {
            if (it.message != 0) stringResource(it.message) else null
        },
        selectedIndex = -1,
        onSelectedIndexChange = { index ->
            options.getOrNull(index)?.let { uninstallType ->
                scope.launch {
                    val result = uninstallConfirmDialog.awaitConfirm(
                        title = context.getString(uninstallType.title),
                        content = context.getString(uninstallType.message),
                    )
                    if (result == ConfirmResult.Confirmed) {
                        withLoading {
                            when (uninstallType) {
                                UninstallType.TEMPORARY -> showTodo()
                                UninstallType.PERMANENT -> navigator.push(Route.Flash.uninstall())
                                UninstallType.RESTORE_STOCK_IMAGE -> navigator.push(Route.Flash.restore())
                                UninstallType.NONE -> Unit
                            }
                        }
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopBar(
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    AppTopAppBar(
        title = {
            Text(text = stringResource(R.string.settings))
        },
        scrollBehavior = scrollBehavior,
    )
}
