package org.bakasu.bakasu.ui.wear.screen.module

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Wysiwyg
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.flow.SharedFlow
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AppControlAction
import org.bakasu.bakasu.domain.model.AppProfile
import org.bakasu.bakasu.domain.model.AppProfileMode
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.InstalledAppGroup
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleActions
import org.bakasu.bakasu.domain.model.ModuleShortcutType
import org.bakasu.bakasu.domain.model.ProfileTemplate
import org.bakasu.bakasu.domain.model.profileMode
import org.bakasu.bakasu.domain.model.withMode
import org.bakasu.bakasu.domain.model.withTemplate
import org.bakasu.bakasu.ui.component.PackageIcon
import org.bakasu.bakasu.ui.util.ActivityResumeEffect
import org.bakasu.bakasu.ui.viewmodel.AppProfileUiAction
import org.bakasu.bakasu.ui.viewmodel.AppProfileUiEvent
import org.bakasu.bakasu.ui.viewmodel.AppProfileUiState
import org.bakasu.bakasu.ui.viewmodel.AppProfileViewModel
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiAction
import org.bakasu.bakasu.ui.viewmodel.TemplateViewModel
import org.bakasu.bakasu.ui.wear.Navigator
import org.bakasu.bakasu.ui.wear.OperationsPage
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.SuperUserPanel
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.AppProfileConfig
import org.bakasu.bakasu.ui.wear.component.AppProfileModePage
import org.bakasu.bakasu.ui.wear.component.AppProfileTemplateChoicePage
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.ModuleHeader
import org.bakasu.bakasu.ui.wear.component.ModuleInfoCard
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScaledItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SearchPage
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.labelRes
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.rememberSearchSubmission
import org.bakasu.bakasu.ui.wear.screen.main.superUserListViewModel
import org.bakasu.bakasu.ui.wear.screen.profile.AllowlistBackupPage
import org.bakasu.bakasu.ui.wear.screen.search.AppSearchResults
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinActivityViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun ModuleDetail(
    module: InstalledModule?,
    onBack: () -> Unit,
    onEnabledChange: (String, Boolean) -> Unit,
    onRemove: (String, Boolean) -> Unit,
    onWebUi: (InstalledModule) -> Unit,
    onExecute: (InstalledModule) -> Unit,
    onUpdate: (InstalledModule) -> Unit,
    onUpdateSource: () -> Unit,
    onSelectBuild: (() -> Unit)?,
    artwork: CatalogModule? = null,
    removalPending: Boolean = false,
    onAddShortcut: (InstalledModule, ModuleShortcutType) -> Unit,
) {
    if (module == null) {
        ScreenList(onBack = onBack) { spec ->
            item {
                PageHeader(spec, stringResource(R.string.unknown_module))
            }
            item { EmptyState(spec, Icons.Rounded.Extension, stringResource(R.string.repo_module_unavailable)) }
        }
        return
    }

    val actions = ModuleActions(module, removalPending)
    val unknown = stringResource(R.string.unknown)
    val removeDialog = rememberConfirmDialog(
        title = stringResource(AppR.string.wear_uninstall_module),
        message = stringResource(if (module.metamodule) AppR.string.wear_metamodule_uninstall_message else AppR.string.wear_uninstall_message),
        destructive = true,
        subject = module.name,
        onConfirm = { onRemove(module.dirId, true) },
    )
    ScreenList(onBack = onBack, itemSpacing = 2.dp, topContentPadding = 12.dp) { spec ->
        item {
            ModuleHeader(spec, module, artwork)
        }

        item { SectionHeader(spec, stringResource(AppR.string.wear_module_information)) }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Person, stringResource(R.string.module_author), module.author.ifBlank { unknown }) } }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Tag, stringResource(AppR.string.wear_details), module.id) } }
        if (module.description.isNotBlank()) {
            item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Description, stringResource(AppR.string.wear_description), module.description) } }
        }
        item { SectionHeader(spec, stringResource(AppR.string.wear_module_operations)) }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(AppR.string.wear_enable_module),
                module.enabled,
                { onEnabledChange(module.dirId, it) },
                enabled = actions.canToggle,
                icon = Icons.Rounded.PowerSettingsNew,
                secondaryLabel = stringResource(if (module.enabled) AppR.string.wear_enabled else AppR.string.wear_disabled),
            )
        }
        if (module.hasWebUi) {
            item {
                ActionButton(
                    spec,
                    Icons.AutoMirrored.Rounded.Wysiwyg,
                    stringResource(AppR.string.wear_webui),
                    { onWebUi(module) },
                    enabled = actions.canOpenWebUi,
                    onLongClick = { onAddShortcut(module, ModuleShortcutType.WebUI) },
                    onLongClickLabel = stringResource(R.string.module_shortcut_title),
                    secondaryText = stringResource(AppR.string.wear_webui_summary),
                    compact = true,
                )
            }
        }
        if (module.hasActionScript) {
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.PlayArrow,
                    stringResource(R.string.action),
                    { onExecute(module) },
                    enabled = actions.canExecute,
                    secondaryText = stringResource(AppR.string.wear_action_summary),
                    onLongClick = { onAddShortcut(module, ModuleShortcutType.Action) },
                    onLongClickLabel = stringResource(R.string.module_shortcut_title),
                    compact = true,
                )
            }
        }
        module.moduleUpdate?.takeIf { it.zipUrl.isNotBlank() || it.actionsArtifact != null }?.let { update ->
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.Update,
                    stringResource(R.string.module_update),
                    { onUpdate(module) },
                    enabled = actions.canUpdate,
                    secondaryText = stringResource(AppR.string.wear_update_to, update.version),
                    compact = true,
                )
            }
        }
        module.actionsUpdateError?.let { error ->
            item {
                ModuleInfoCard(spec, compact = true) {
                    InfoRow(Icons.Rounded.Error, stringResource(R.string.actions_update_failed), error.resolve(LocalResources.current))
                }
            }
        }
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.actions_update_source),
                onUpdateSource,
                icon = Icons.Rounded.CloudSync,
            )
        }
        if (onSelectBuild != null) {
            item {
                SettingsJumpPageWidget(
                    spec,
                    stringResource(R.string.actions_select_build),
                    onSelectBuild,
                    icon = Icons.Rounded.History,
                )
            }
        }
        item {
            ActionButton(
                spec,
                if (actions.restoring) Icons.Rounded.Restore else Icons.Rounded.Delete,
                stringResource(if (actions.restoring) AppR.string.wear_restore_module else R.string.uninstall),
                if (actions.restoring) ({ onRemove(module.dirId, false) }) else removeDialog::show,
                enabled = actions.canChangeRemoval,
                isLoading = removalPending,
                secondaryText = stringResource(if (actions.restoring) AppR.string.wear_restore_module_summary else AppR.string.wear_uninstall_summary),
                colors = if (actions.restoring) {
                    ButtonDefaults.filledTonalButtonColors()
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer,
                        iconColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                },
                compact = true,
            )
        }
    }
}

@Composable
fun AppProfileModeRoute(
    uid: Int,
    packageName: String,
    appLabel: String,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
) {
    val viewModel = koinViewModel<AppProfileViewModel>(
        key = "wear-app-profile-mode-$uid-$packageName",
        parameters = { parametersOf(uid, packageName) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    AppProfileModeRoute(uid, packageName, appLabel, onBack, onOpen, state, viewModel.events, viewModel::dispatch)
}

@Composable
private fun AppProfileModeRoute(
    uid: Int,
    packageName: String,
    appLabel: String,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    state: AppProfileUiState,
    events: SharedFlow<AppProfileUiEvent>,
    onAction: (AppProfileUiAction) -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    var hasResumed by rememberSaveable { mutableStateOf(false) }
    var destinationAfterSave by remember { mutableStateOf<Route?>(null) }
    val failed = stringResource(R.string.failed_to_update_app_profile, appLabel)
    val failedSepolicy = stringResource(R.string.failed_to_update_sepolicy, appLabel)

    fun navigate(destination: Route) {
        if (destination is Route.App) onBack() else onOpen(destination)
    }

    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is AppProfileUiEvent.Error -> {
                    destinationAfterSave = null
                    error = failed
                }

                AppProfileUiEvent.SepolicyUpdateFailed -> {
                    destinationAfterSave = null
                    error = failedSepolicy
                }

                AppProfileUiEvent.Saved -> {
                    error = null
                    val destination = destinationAfterSave
                    destinationAfterSave = null
                    if (destination != null) navigate(destination)
                }

                AppProfileUiEvent.ForceStopped -> Unit
            }
        }
    }
    ActivityResumeEffect(events) {
        if (hasResumed) {
            onAction(AppProfileUiAction.Load)
        } else {
            hasResumed = true
        }
    }
    FeedbackEffect(error) { error = null }

    val profile = state.profile
    if (profile == null) {
        ScreenList(isLoading = state.isLoading, onBack = onBack) { spec ->
            item { PageHeader(spec, stringResource(R.string.profile)) }
            if (!state.isLoading) item { EmptyState(spec, Icons.Rounded.Apps, stringResource(R.string.no_apps_found)) }
        }
    } else {
        AppProfileModePage(
            profile = profile,
            onBack = onBack,
            onChooseProfile = {
                if (!profile.allowSu && it == profile) {
                    onBack()
                } else {
                    destinationAfterSave = if (profile.allowSu) null else Route.App(uid, packageName)
                    onAction(AppProfileUiAction.Save(it))
                }
            },
            onChooseTemplate = { onOpen(Route.AppProfileTemplateChoice(uid, packageName)) },
            onChooseCustom = {
                val customProfile = profile.withMode(AppProfileMode.CUSTOM)
                val destination = if (profile.allowSu) Route.AppProfileCustom(uid, packageName) else Route.App(uid, packageName)
                if (customProfile == profile) {
                    navigate(destination)
                } else {
                    destinationAfterSave = destination
                    onAction(AppProfileUiAction.Save(customProfile))
                }
            },
        )
    }
}

@Composable
fun AppProfileTemplateChoiceRoute(
    uid: Int,
    packageName: String,
    onBack: () -> Unit,
    onViewTemplate: (String) -> Unit,
    templateViewModel: TemplateViewModel,
    isPageLoading: Boolean,
    isManualRefreshing: Boolean,
    onOpenPanel: (() -> Unit)?,
    query: String = "",
    onEditSearch: (() -> Unit)? = null,
    onSaved: () -> Unit = onBack,
) {
    val viewModel = koinViewModel<AppProfileViewModel>(
        key = "wear-app-profile-template-$uid-$packageName",
        parameters = { parametersOf(uid, packageName) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val templates by templateViewModel.uiState.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.operation_failed)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AppProfileUiEvent.Error, AppProfileUiEvent.SepolicyUpdateFailed -> error = failed

                AppProfileUiEvent.Saved -> {
                    error = null
                    onSaved()
                }

                AppProfileUiEvent.ForceStopped -> Unit
            }
        }
    }
    FeedbackEffect(error) { error = null }

    val profile = state.profile
    if (profile == null) {
        ScreenList(isLoading = state.isLoading && onEditSearch == null, isRefreshing = state.isLoading && onEditSearch != null, onBack = onBack) { spec ->
            item { PageHeader(spec, stringResource(R.string.profile_template)) }
            if (onEditSearch != null) {
                item { ActionButton(spec, Icons.Rounded.Search, query, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
            }

            if (!state.isLoading) item { EmptyState(spec, Icons.Rounded.Apps, stringResource(R.string.no_apps_found)) }
        }
    } else {
        AppProfileTemplateChoicePage(
            profile = profile,
            templates = org.bakasu.bakasu.ui.viewmodel.filterProfileTemplates(templates.templateList, query),
            isRefreshing = isManualRefreshing && !isPageLoading,
            isLoading = templates.isLoading || isPageLoading,
            loadFailed = templates.loadFailed,
            onBack = onBack,
            onViewTemplate = onViewTemplate,
            onOpenPanel = onOpenPanel,
            query = query,
            onEditSearch = onEditSearch,
            noMatches = query.isNotBlank() && templates.templateList.isNotEmpty(),
            onChoose = { template: ProfileTemplate ->
                viewModel.dispatch(
                    AppProfileUiAction.Save(
                        profile.withTemplate(template),
                    ),
                )
            },
        )
    }
}

@Composable
fun AppProfileCustomRoute(
    uid: Int,
    packageName: String,
    appLabel: String,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    templates: org.bakasu.bakasu.ui.viewmodel.TemplateUiState,
    onNonRootProfile: () -> Unit,
) {
    val viewModel = koinViewModel<AppProfileViewModel>(
        key = "wear-app-profile-custom-$uid-$packageName",
        parameters = { parametersOf(uid, packageName) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    AppProfileCustomRoute(uid, packageName, appLabel, onBack, onOpen, templates, onNonRootProfile, state, viewModel.events, viewModel::dispatch)
}

@Composable
private fun AppProfileCustomRoute(
    uid: Int,
    packageName: String,
    appLabel: String,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    templates: org.bakasu.bakasu.ui.viewmodel.TemplateUiState,
    onNonRootProfile: () -> Unit,
    state: AppProfileUiState,
    events: SharedFlow<AppProfileUiEvent>,
    onAction: (AppProfileUiAction) -> Unit,
) {
    var hasResumed by rememberSaveable { mutableStateOf(false) }
    ActivityResumeEffect(events) {
        if (hasResumed) onAction(AppProfileUiAction.Load) else hasResumed = true
    }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.failed_to_update_app_profile, appLabel)
    val failedSepolicy = stringResource(R.string.failed_to_update_sepolicy, appLabel)

    LaunchedEffect(events) {
        events.collect { event ->
            error = when (event) {
                is AppProfileUiEvent.Error -> failed
                AppProfileUiEvent.SepolicyUpdateFailed -> failedSepolicy
                AppProfileUiEvent.Saved, AppProfileUiEvent.ForceStopped -> null
            }
        }
    }
    FeedbackEffect(error) { error = null }

    val profile = state.profile
    LaunchedEffect(profile?.allowSu) {
        if (profile != null && !profile.allowSu) onNonRootProfile()
    }
    if (profile?.allowSu == true) {
        AppProfileConfig(
            profile,
            state.sepolicyValid,
            { onAction(AppProfileUiAction.ValidateSepolicy(it)) },
            { onAction(AppProfileUiAction.Save(it)) },
            onManageTemplates = { onOpen(Route.Templates) },
            onViewTemplate = { onOpen(Route.TemplateEditor(it, readOnly = true, creation = false)) },
            onBack = onBack,
            templates = templates,
            onChooseTemplate = { onOpen(Route.AppProfileTemplateChoice(uid, packageName)) },
        )
    } else {
        ScreenList(isLoading = state.isLoading, onBack = onBack) { spec ->
            item { PageHeader(spec, stringResource(R.string.profile_custom)) }
        }
    }
}

@Composable
fun AppDetail(
    group: InstalledAppGroup?,
    isManager: Boolean,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
) {
    if (group == null) {
        ScreenList(onBack = onBack) { spec ->
            item {
                PageHeader(spec, stringResource(R.string.profile))
            }
            item { EmptyState(spec, Icons.Rounded.Apps, stringResource(R.string.no_apps_found)) }
        }
        return
    }

    val viewModel = koinViewModel<AppProfileViewModel>(
        key = "wear-app-${group.uid}-${group.profileKey}",
        parameters = { parametersOf(group.uid, group.profileKey) },
    )
    val controls = koinViewModel<AppProfileViewModel>(
        key = "wear-app-actions-${group.uid}-${group.profileKey}",
        parameters = { parametersOf(group.uid, group.profileKey) },
    )
    var controlError by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.operation_failed)
    val forceStopped = stringResource(R.string.force_stop_app_success)
    val context = LocalContext.current
    LaunchedEffect(controls) {
        controls.events.collect { event ->
            if (event is AppProfileUiEvent.Error) controlError = failed
            if (event == AppProfileUiEvent.ForceStopped) {
                makeText(context, forceStopped, LENGTH_SHORT).show()
            }
        }
    }
    FeedbackEffect(controlError) { controlError = null }
    val state by viewModel.state.collectAsStateWithLifecycle()
    AppDetail(group, isManager, onBack, onOpen, state, viewModel.events, viewModel::dispatch) { action ->
        controls.dispatch(AppProfileUiAction.ControlApp(action))
    }
}

@Composable
private fun AppDetail(
    group: InstalledAppGroup,
    isManager: Boolean,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    state: AppProfileUiState,
    events: SharedFlow<AppProfileUiEvent>,
    onAction: (AppProfileUiAction) -> Unit,
    onControlApp: (AppControlAction) -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    var hasResumed by rememberSaveable { mutableStateOf(false) }
    var umountShown by rememberSaveable {
        mutableStateOf(state.profile?.let { !isManager && !it.allowSu && !it.nonRootUseDefault })
    }
    val umountVisibility = remember(umountShown != null) { MutableTransitionState(umountShown == true) }
    LaunchedEffect(state.profile, state.isLoading, isManager) {
        if (!state.isLoading) {
            state.profile?.let {
                val visible = !isManager && !it.allowSu && !it.nonRootUseDefault
                umountShown = visible
                umountVisibility.targetState = visible
            }
        }
    }
    val failed = stringResource(R.string.failed_to_update_app_profile, group.mainApp.label)
    val failedSepolicy = stringResource(R.string.failed_to_update_sepolicy, group.mainApp.label)
    val suNotAllowed = stringResource(R.string.su_not_allowed, group.mainApp.label)
    val save: (AppProfile) -> Unit = { profile ->
        if (profile.allowSu && group.uid < 2000 && group.uid != 1000) {
            error = suNotAllowed
        } else {
            onAction(AppProfileUiAction.Save(profile))
        }
    }
    LaunchedEffect(events) {
        events.collect { event ->
            error = when (event) {
                is AppProfileUiEvent.Error -> failed
                AppProfileUiEvent.SepolicyUpdateFailed -> failedSepolicy
                AppProfileUiEvent.Saved, AppProfileUiEvent.ForceStopped -> null
            }
        }
    }
    ActivityResumeEffect(events) {
        if (hasResumed) {
            onAction(AppProfileUiAction.Load)
        } else {
            hasResumed = true
        }
    }

    val affectedApps = if (state.isLoading) {
        emptyList()
    } else {
        state.appGroup?.apps.orEmpty()
            .filter { it.packageName != group.primaryPackageName }
            .distinctBy { it.packageName }
    }
    FeedbackEffect(error) { error = null }
    ScreenList(isLoading = state.isLoading && state.profile == null, onBack = onBack) { spec ->
        val profile = state.profile
        if (profile != null) {
            item {
                ModuleInfoCard(spec) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PackageIcon(
                            packageName = if (group.isWebViewZygote) "android" else group.mainApp.packageName,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.LargeIconSize),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(group.mainApp.label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            AutoMarqueeText(
                                group.mainApp.displayIdentifier,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
            item { SectionHeader(spec, stringResource(AppR.string.wear_authorization)) }
            item {
                SettingsSwitchWidget(
                    spec,
                    label = stringResource(R.string.superuser),
                    checked = profile.allowSu,
                    onCheckedChange = { save(profile.copy(allowSu = it)) },
                    enabled = !isManager && !group.isWebViewZygote,
                    icon = Icons.Rounded.Security,
                    secondaryLabel = stringResource(AppR.string.wear_root_access),
                )
            }
            item {
                SettingsJumpPageWidget(
                    spec,
                    stringResource(AppR.string.wear_profile_mode),
                    { onOpen(Route.AppProfileMode(group.uid, group.profileKey)) },
                    icon = Icons.Rounded.AccountCircle,
                    enabled = !isManager,
                    description = stringResource(profile.profileMode().labelRes),
                )
            }
            item(key = "umount-modules") {
                ScaledItem(transformationSpec = spec) {
                    AnimatedVisibility(
                        visibleState = umountVisibility,
                        enter = fadeIn(tween(120, delayMillis = 180)) + expandVertically(tween(180), expandFrom = Alignment.Top, clip = false),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(180, delayMillis = 120), shrinkTowards = Alignment.Top, clip = false),
                    ) {
                        SettingsSwitchWidget(
                            spec,
                            stringResource(R.string.profile_umount_modules),
                            profile.umountModules,
                            { save(profile.copy(umountModules = it, nonRootUseDefault = false)) },
                            secondaryLabel = stringResource(R.string.profile_umount_modules_summary),
                            icon = Icons.Rounded.Extension,
                            transformed = false,
                            transformSurface = false,
                        )
                    }
                }
            }
            if (affectedApps.isNotEmpty() || !group.isWebViewZygote) {
                item { SectionHeader(spec, stringResource(AppR.string.wear_app_operations)) }
            }
            if (affectedApps.isNotEmpty()) {
                item {
                    SettingsJumpPageWidget(
                        spec,
                        stringResource(R.string.affected_applications),
                        { onOpen(Route.AffectedApps(group.uid, group.primaryPackageName)) },
                        icon = Icons.Rounded.Apps,
                        description = stringResource(AppR.string.wear_same_uid_apps),
                    )
                }
            }
            if (!group.isWebViewZygote) {
                listOf(AppControlAction.LAUNCH to R.string.launch_app, AppControlAction.FORCE_STOP to R.string.force_stop_app).forEach { (action, label) ->
                    item {
                        ActionButton(
                            spec,
                            if (action == AppControlAction.LAUNCH) Icons.Rounded.PlayArrow else Icons.Rounded.PowerSettingsNew,
                            stringResource(label),
                            { onControlApp(action) },
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        )
                    }
                }
            }
        }
        if (profile == null && !state.isLoading) {
            item { LoadFailureContent(spec) }
        }
    }
}

@Composable
fun AffectedAppsPage(uid: Int, packageName: String, onBack: () -> Unit) {
    val viewModel = koinViewModel<AppProfileViewModel>(
        key = "wear-app-$uid-$packageName",
        parameters = { parametersOf(uid, packageName) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val apps = if (state.isLoading) {
        emptyList()
    } else {
        state.appGroup?.apps.orEmpty()
            .filter { it.packageName != packageName }
            .distinctBy { it.packageName }
    }
    ScreenList(isLoading = state.isLoading, onBack = onBack, tonalFooter = true) { spec ->
        item { PageHeader(spec, stringResource(R.string.affected_applications)) }
        if (!state.isLoading && apps.isEmpty()) {
            item { EmptyState(spec, Icons.Rounded.Apps, stringResource(R.string.no_apps_found)) }
        }
        apps.forEach { app ->
            item(key = app.packageName) {
                InfoCard(spec) {
                    InfoRow(app.label, app.displayIdentifier) {
                        PackageIcon(
                            packageName = if (app.isWebViewZygote) "android" else app.packageName,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.ExtraLargeIconSize),
                        )
                    }
                }
            }
        }
    }
}

internal fun EntryProviderScope<NavKey>.appEntries(navigator: Navigator, templateLoading: TemplateChoiceLoading) {
    entry<Route.App> { route ->
        val superUserViewModel = superUserListViewModel()
        val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
        val group = superuser.appGroupList.firstOrNull {
            it.uid == route.uid && it.profileKey == route.packageName
        }
        AppDetail(
            group = group,
            isManager = group?.uid?.let { it in superuser.managerUids } == true,
            onBack = navigator::back,
            onOpen = navigator::open,
        )
    }
    entry<Route.AffectedApps> { route ->
        AffectedAppsPage(route.uid, route.packageName, onBack = navigator::back)
    }
    entry<Route.AppProfileMode> { route ->
        val superUserViewModel = superUserListViewModel()
        val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
        AppProfileModeRoute(
            route.uid,
            route.packageName,
            superuser.appGroupList.firstOrNull {
                it.uid == route.uid && it.profileKey == route.packageName
            }?.mainApp?.label ?: route.packageName,
            // A save may finish after Back has already started closing this page.
            onBack = { if (navigator.top == route) navigator.back() },
            onOpen = { destination -> if (navigator.top == route) navigator.open(destination) },
        )
    }
    entry<Route.AppProfileTemplateChoice> { route ->
        AppProfileTemplateChoiceRoute(
            route.uid,
            route.packageName,
            onBack = { if (navigator.top == route) navigator.back() },
            onViewTemplate = { if (navigator.top == route) navigator.open(Route.TemplateEditor(it, true, false)) },
            templateViewModel = koinActivityViewModel(),
            isPageLoading = templateLoading.loading,
            isManualRefreshing = templateLoading.refreshing,
            onOpenPanel = { navigator.open(Route.Operations(OperationsPage.TemplateChoice)) },
        )
    }
    entry<Route.AppProfileTemplateSearch> { route ->
        key(navigator.searchInputVisit) {
            val submission = rememberSearchSubmission(navigator, route)
            SearchPage(stringResource(AppR.string.wear_template_search), "profile-templates", route.query, navigator::back) {
                submission.submit(Route.AppProfileTemplateResults(route.uid, route.packageName, it.trim()), it)
            }
        }
    }
    entry<Route.AppProfileTemplateResults> { route ->
        AppProfileTemplateChoiceRoute(
            route.uid,
            route.packageName,
            onBack = { if (navigator.top == route) navigator.back() },
            onViewTemplate = { if (navigator.top == route) navigator.open(Route.TemplateEditor(it, true, false)) },
            templateViewModel = koinActivityViewModel(),
            isPageLoading = templateLoading.loading,
            isManualRefreshing = templateLoading.refreshing,
            onOpenPanel = null,
            onEditSearch = { navigator.open(Route.AppProfileTemplateSearch(route.uid, route.packageName, route.query)) },
            query = route.query,
            onSaved = { navigator.finishTemplateChoice(route) },
        )
    }
    entry<Route.AppProfileCustom> { route ->
        val superUserViewModel = superUserListViewModel()
        val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
        AppProfileCustomRoute(
            route.uid,
            route.packageName,
            superuser.appGroupList.firstOrNull {
                it.uid == route.uid && it.profileKey == route.packageName
            }?.mainApp?.label ?: route.packageName,
            onBack = navigator::back,
            templates = koinActivityViewModel<TemplateViewModel>().uiState.collectAsStateWithLifecycle().value,
            onOpen = navigator::open,
            onNonRootProfile = {
                if (navigator.top == route) {
                    navigator.back()
                    if (navigator.top == Route.AppProfileMode(route.uid, route.packageName)) navigator.back()
                }
            },
        )
    }
    entry<Route.AppFilter> {
        val superUserViewModel = superUserListViewModel()
        val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
        SuperUserPanel(superuser, navigator::back, superUserViewModel::dispatch)
    }
    entry<Route.AppSearch> {
        val superUserViewModel = superUserListViewModel()
        val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
        key(navigator.searchInputVisit) {
            val submission = rememberSearchSubmission(navigator, Route.AppSearch)
            SearchPage(stringResource(R.string.search_apps), "apps", superuser.search, navigator::back, onAdvanced = { navigator.open(Route.AppFilter) }) {
                submission.submit(Route.AppSearchResults, it) { query ->
                    superUserViewModel.dispatch(SuperUserUiAction.Search(query))
                }
            }
        }
    }
    entry<Route.AppSearchResults>(clazzContentKey = { it.toString() }) {
        val superUserViewModel = superUserListViewModel()
        val superuser by superUserViewModel.uiState.collectAsStateWithLifecycle()
        navigator.ClearSearchOnPop(Route.AppSearchResults) { superUserViewModel.dispatch(SuperUserUiAction.Search("")) }
        AppSearchResults(
            superuser,
            onEdit = { navigator.open(Route.AppSearch) },
            onAppClick = { uid, packageName -> navigator.open(Route.App(uid, packageName)) },
            onBack = navigator::back,
            onRetry = { superUserViewModel.dispatch(SuperUserUiAction.Refresh) },
        )
    }
    entry<Route.AllowlistBackup> {
        AllowlistBackupPage(koinActivityViewModel(), navigator::back)
    }
}
