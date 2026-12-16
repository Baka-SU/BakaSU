package org.bakasu.bakasu.ui.wear.screen.module

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import org.bakasu.bakasu.Natives
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AppProfile
import org.bakasu.bakasu.domain.model.ProfileTemplate
import org.bakasu.bakasu.domain.model.isSELinuxDomainValid
import org.bakasu.bakasu.domain.model.isValidTemplateId
import org.bakasu.bakasu.toRawFlags
import org.bakasu.bakasu.toRootProfileFlags
import org.bakasu.bakasu.ui.viewmodel.TemplateEditorUiAction
import org.bakasu.bakasu.ui.viewmodel.TemplateEditorUiEvent
import org.bakasu.bakasu.ui.viewmodel.TemplateEditorViewModel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.DescriptionText
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.ModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ProfileValue
import org.bakasu.bakasu.ui.wear.component.RootProfileChoicePage
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.profileFieldIcon
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.rootProfileFields
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun TemplatePage(
    state: org.bakasu.bakasu.ui.viewmodel.TemplateUiState,
    onBack: () -> Unit,
    onOpenPanel: (() -> Unit)?,
    onOpenTemplate: (id: String, readOnly: Boolean, creation: Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onRetry: () -> Unit,
    searchResults: Boolean = false,
    onEditSearch: (() -> Unit)? = null,
) {
    val listState = rememberTransformingLazyColumnState()
    val shownTemplates = if (searchResults) state.searchResults else state.templateList
    var pendingDelete by remember { mutableStateOf<ProfileTemplate?>(null) }
    val deleteDialog = rememberConfirmDialog(
        stringResource(R.string.app_profile_template_delete),
        pendingDelete?.let { stringResource(AppR.string.wear_template_delete_message, it.name.ifBlank { it.id }) }.orEmpty(),
        destructive = true,
    ) {
        pendingDelete?.let { onDelete(it.id) }
        pendingDelete = null
    }
    ScreenList(
        pageTitle = stringResource(if (searchResults) AppR.string.wear_template_search else R.string.settings_profile_template),
        isLoading = state.isLoading && !searchResults,
        isRefreshing = searchResults && state.isLoading || state.isRefreshing && !state.isLoading,
        onBack = onBack,
        onConfirm = onRetry.takeIf { state.loadFailed && !state.isLoading },
        confirmLabel = stringResource(R.string.network_retry),
        confirmIcon = Icons.Rounded.Refresh,
        confirmEnabled = !state.isRefreshing,
        listState = listState,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = !searchResults,
        panelLabel = stringResource(AppR.string.wear_operations),
    ) { spec ->
        if (onEditSearch != null) {
            item { ActionButton(spec, Icons.Rounded.Search, state.search, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
        }
        if (state.isLoading) return@ScreenList
        if (state.loadFailed) {
            item { LoadFailureContent(spec) }
        }
        if (!state.loadFailed && shownTemplates.isEmpty()) {
            item { EmptyState(spec, Icons.Rounded.Description, stringResource(if (searchResults) AppR.string.wear_template_no_matches else AppR.string.wear_template_empty)) }
        }
        lazySegmentedColumn(shownTemplates, { it.id }) { template ->
            val row: @Composable () -> Unit = {
                SettingsJumpPageWidget(
                    spec,
                    template.name.ifBlank { template.id },
                    { onOpenTemplate(template.id, !template.local, false) },
                    icon = Icons.Rounded.Description,
                    description = template.description.ifBlank { null },
                    transformed = !template.local,
                )
            }
            if (!template.local) {
                row()
                return@lazySegmentedColumn
            }
            ModuleSwipeActions(
                spec,
                listState.isScrollInProgress,
                primary = IconAction(
                    Icons.Rounded.Delete,
                    stringResource(R.string.app_profile_template_delete),
                    onClick = {
                        pendingDelete = template
                        deleteDialog.show()
                    },
                    destructive = true,
                ),
                content = row,
            )
        }
    }
}

@Composable
fun TemplateEditor(id: String, readOnly: Boolean, creation: Boolean, registerBack: ((() -> Unit)?) -> Unit = {}, onBack: () -> Unit) {
    val viewModel = koinViewModel<TemplateEditorViewModel>(parameters = { parametersOf(id, readOnly, creation) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val created = stringResource(AppR.string.wear_template_created)
    val failed = stringResource(R.string.app_profile_template_save_failed)
    LaunchedEffect(viewModel, context, created, failed) {
        viewModel.events.collect { event ->
            when (event) {
                TemplateEditorUiEvent.Deleted -> onBack()

                TemplateEditorUiEvent.Saved -> {
                    if (creation) {
                        makeText(context, created, LENGTH_SHORT).show()
                    }
                    onBack()
                }

                is TemplateEditorUiEvent.Error -> {
                    makeText(context, failed, LENGTH_SHORT).show()
                }
            }
        }
    }
    val template = state.template
    val validId = isValidTemplateId(template.id)
    val rootDraft = AppProfile(
        name = template.id,
        uid = template.uid,
        gid = template.gid,
        groups = template.groups,
        capabilities = template.capabilities,
        namespace = template.namespace,
        context = template.context,
        rules = template.rules.joinToString("\n"),
        flags = template.flags.mapNotNull { Natives.Profile.RootProfileFlag.entries.getOrNull(it) }.toRawFlags(),
    )
    val updateRootDraft: (AppProfile) -> Unit = {
        viewModel.dispatch(
            TemplateEditorUiAction.Update(
                template.copy(
                    uid = it.uid,
                    gid = it.gid,
                    groups = it.groups,
                    capabilities = it.capabilities,
                    namespace = it.namespace,
                    context = it.context,
                    rules = if (it.rules == rootDraft.rules) template.rules else it.rules.split("\n"),
                    flags = it.flags.toRootProfileFlags().map { flag -> flag.ordinal },
                ),
            ),
        )
    }
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.TemplateEditor(id, readOnly, creation))
    val leave by rememberUpdatedState {
        if (navigator.backStack.size > 1) {
            navigator.back()
        } else {
            onBack()
        }
    }
    DisposableEffect(viewModel) {
        registerBack { leave() }
        onDispose { registerBack(null) }
    }
    val metadata = buildList {
        if (creation) add(R.string.app_profile_template_id)
        if (!readOnly || template.name.isNotBlank()) add(R.string.app_profile_template_name)
        if (!readOnly || template.description.isNotBlank()) add(R.string.app_profile_template_description)
    }
    fun fieldText(field: Int) = when (field) {
        R.string.app_profile_template_id -> template.id
        R.string.app_profile_template_name -> template.name
        else -> template.description
    }
    SubNavigation(navigator) { route ->
        if (route is Route.ProfileChoice && !state.loading && state.loadFailure == null) {
            RootProfileChoicePage(route.choice, rootDraft, updateRootDraft) {
                if (navigator.top == route) navigator.back()
            }
            return@SubNavigation
        }
        ScreenList(
            isLoading = state.loading,
            onBack = { leave() },
            confirmEnabled = !state.saving && !state.loading && (state.loadFailure != null || validId && template.name.isNotEmpty() && isSELinuxDomainValid(template.context) && (creation || state.dirty)),
            onConfirm = when {
                state.loadFailure != null -> ({ viewModel.dispatch(TemplateEditorUiAction.Load) })

                !readOnly -> (
                    {
                        val rules = template.rules.filter(String::isNotBlank)
                        if (rules != template.rules) viewModel.dispatch(TemplateEditorUiAction.Update(template.copy(rules = rules)))
                        viewModel.dispatch(TemplateEditorUiAction.Save)
                    }
                    )

                else -> null
            },
            confirmLabel = stringResource(if (state.loadFailure != null) R.string.network_retry else R.string.app_profile_template_save),
            confirmIcon = if (state.loadFailure != null) Icons.Rounded.Refresh else Icons.Rounded.Save,
        ) { spec ->
            item { PageHeader(spec, stringResource(route.titleResource)) }
            if (state.loadFailure != null) {
                item { LoadFailureContent(spec) }
                return@ScreenList
            }
            if (state.loading) return@ScreenList
            if (!creation) {
                item { DescriptionText(spec, template.id) }
                if (template.author.isNotBlank()) item { DescriptionText(spec, template.author) }
            }
            lazySegmentedColumn(metadata, { it }) { field ->
                val text = fieldText(field)
                if (readOnly) {
                    ProfileValue(spec, field, text)
                    return@lazySegmentedColumn
                }
                var touched by rememberSaveable { mutableStateOf(false) }
                val error = when {
                    !touched -> null
                    field == R.string.app_profile_template_id && !validId -> stringResource(R.string.app_profile_template_id_invalid)
                    field == R.string.app_profile_template_name && text.isEmpty() -> stringResource(AppR.string.wear_template_name_empty)
                    else -> null
                }
                SettingsTextFieldWidget(
                    spec,
                    stringResource(field),
                    text,
                    { value ->
                        touched = true
                        val updated = when (field) {
                            R.string.app_profile_template_id -> template.copy(id = value)
                            R.string.app_profile_template_name -> template.copy(name = value)
                            else -> template.copy(description = value)
                        }
                        viewModel.dispatch(TemplateEditorUiAction.Update(updated))
                    },
                    icon = profileFieldIcon(field),
                    multiline = field == R.string.app_profile_template_description,
                    errorHint = error,
                )
            }
            rootProfileFields(
                spec,
                rootDraft,
                updateRootDraft,
                onOpenChoice = { navigator.open(Route.ProfileChoice(it)) },
                readOnlyTemplate = template.takeIf { readOnly },
            )
        }
    }
}
