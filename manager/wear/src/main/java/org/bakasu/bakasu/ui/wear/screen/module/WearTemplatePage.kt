package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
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
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.LocalWearToast
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearDescriptionText
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearProfileValue
import org.bakasu.bakasu.ui.wear.component.WearRootProfileChoicePage
import org.bakasu.bakasu.ui.wear.component.WearRootProfileFields
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.WearSwipeToDelete
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.wearProfileFieldIcon
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.ui.wear.titleResource
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun WearTemplatePage(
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
    // Local templates are deleted only after confirmation; cloud templates stay read-only.
    var pendingDelete by remember { mutableStateOf<ProfileTemplate?>(null) }
    val deleteDialog = rememberWearConfirmDialog(
        stringResource(R.string.app_profile_template_delete),
        pendingDelete?.let { stringResource(WearR.string.wear_template_delete_message, it.name.ifBlank { it.id }) }.orEmpty(),
        destructive = true,
    ) {
        pendingDelete?.let { onDelete(it.id) }
        pendingDelete = null
    }
    WearList(
        pageTitle = stringResource(if (searchResults) WearR.string.wear_template_search else R.string.settings_profile_template),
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
        panelLabel = stringResource(WearR.string.wear_operations),
    ) { spec ->
        if (onEditSearch != null) {
            item { WearActionButton(spec, Icons.Rounded.Search, state.search, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
        }
        if (state.isLoading) return@WearList
        if (state.loadFailed) {
            item { WearLoadFailureContent(spec) }
        }
        if (!state.loadFailed && !state.isLoading && shownTemplates.isEmpty()) {
            item { WearEmptyState(spec, Icons.Rounded.Description, stringResource(if (searchResults) WearR.string.wear_template_no_matches else WearR.string.wear_template_empty)) }
        }
        // Items are keyed by the template ID, so a reveal stays with its template as the list changes.
        LazySegmentedColumn(shownTemplates, { it.id }) { template ->
            val row: @Composable () -> Unit = {
                WearSettingsJumpPageWidget(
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
                return@LazySegmentedColumn
            }
            WearSwipeToDelete(
                spec,
                listState.isScrollInProgress,
                stringResource(R.string.app_profile_template_delete),
                onDelete = {
                    pendingDelete = template
                    deleteDialog.show()
                },
                content = row,
            )
        }
    }
}

@Composable
internal fun WearTemplateEditor(id: String, readOnly: Boolean, creation: Boolean, registerBack: ((() -> Unit)?) -> Unit = {}, onBack: () -> Unit) {
    val viewModel = koinViewModel<TemplateEditorViewModel>(parameters = { parametersOf(id, readOnly, creation) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val toast = LocalWearToast.current
    val created = stringResource(WearR.string.wear_template_created)
    val failed = stringResource(R.string.app_profile_template_save_failed)
    LaunchedEffect(viewModel, toast, created, failed) {
        viewModel.events.collect { event ->
            when (event) {
                TemplateEditorUiEvent.Deleted -> onBack()

                TemplateEditorUiEvent.Saved -> {
                    if (creation) toast.show(created)
                    onBack()
                }

                is TemplateEditorUiEvent.Error -> toast.show(failed)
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
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.TemplateEditor(id, readOnly, creation))
    val leave by rememberUpdatedState<() -> Unit> {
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
    WearSubNavigation(navigator) { route ->
        if (route is WearRoute.ProfileChoice && !state.loading && state.loadFailure == null) {
            WearRootProfileChoicePage(route.choice, rootDraft, updateRootDraft) {
                if (navigator.top == route) navigator.back()
            }
            return@WearSubNavigation
        }
        WearList(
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
            item { WearPageHeader(spec, stringResource(route.titleResource(R.string.manage_app_profile))) }
            if (state.loadFailure != null) {
                item { WearLoadFailureContent(spec) }
                return@WearList
            }
            if (state.loading) return@WearList
            if (!creation) {
                item { WearDescriptionText(spec, template.id) }
                if (template.author.isNotBlank()) item { WearDescriptionText(spec, template.author) }
            }
            LazySegmentedColumn(metadata, { it }) { field ->
                val text = fieldText(field)
                if (readOnly) {
                    WearProfileValue(spec, field, text)
                    return@LazySegmentedColumn
                }
                var touched by rememberSaveable { mutableStateOf(false) }
                val error = when {
                    !touched -> null
                    field == R.string.app_profile_template_id && !validId -> stringResource(R.string.app_profile_template_id_invalid)
                    field == R.string.app_profile_template_name && text.isEmpty() -> stringResource(WearR.string.wear_template_name_empty)
                    else -> null
                }
                WearSettingsTextFieldWidget(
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
                    icon = wearProfileFieldIcon(field),
                    multiline = field == R.string.app_profile_template_description,
                    errorHint = error,
                )
            }
            WearRootProfileFields(
                spec,
                rootDraft,
                updateRootDraft,
                onOpenChoice = { navigator.open(WearRoute.ProfileChoice(it)) },
                readOnlyTemplate = template.takeIf { readOnly },
            )
        }
    }
}
