package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsSourceMode
import org.bakasu.bakasu.domain.model.actionsEvents
import org.bakasu.bakasu.ui.viewmodel.ActionsSourceViewModel
import org.bakasu.bakasu.ui.wear.ActionsSourceField
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.DescriptionText
import org.bakasu.bakasu.ui.wear.component.ErrorDialog
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ActionsSourcePage(moduleId: String, updateJson: String, onBack: () -> Unit, onLogin: () -> Unit, onSaved: () -> Unit) {
    val viewModel = koinViewModel<ActionsSourceViewModel>(parameters = { parametersOf(moduleId, updateJson) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.ActionsSource(moduleId))
    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(state.saved) { if (state.saved) onSaved() }
    ErrorDialog(state.message?.resolve(LocalResources.current), viewModel::clearMessage)
    SubNavigation(navigator) { route ->
        when (route) {
            Route.ActionsMode -> ChoicePage(
                title = stringResource(route.titleResource),
                choices = ActionsSourceMode.entries.map { it.value to stringResource(it.label) },
                selected = state.source.mode,
                onBack = navigator::back,
            ) {
                viewModel.setMode(it)
                navigator.back()
            }

            is Route.ActionsChoice -> ActionsChoicePage(viewModel, route.field, navigator::back)

            Route.ActionsEvents -> ActionsEventsPage(viewModel, navigator::back)

            else -> ActionsSourceForm(viewModel, onBack, onLogin, navigator::open)
        }
    }
}

@Composable
private fun ActionsSourceForm(viewModel: ActionsSourceViewModel, onBack: () -> Unit, onLogin: () -> Unit, onOpen: (Route) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val source = state.source
    ScreenList(
        pageTitle = stringResource(R.string.actions_source_title),
        onBack = onBack,
        isLoading = !state.loaded,
        isRefreshing = state.loaded && state.busy,
        onConfirm = viewModel::save,
        confirmLabel = stringResource(R.string.actions_save),
        confirmEnabled = state.loaded && !state.busy,
    ) { spec ->
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.actions_update_source),
                { onOpen(Route.ActionsMode) },
                icon = Icons.Rounded.CloudSync,
                description = ActionsSourceMode.entries.firstOrNull { it.value == source.mode }?.let { stringResource(it.label) },
            )
        }
        if (source.mode != ActionsSourceMode.Actions.value) return@ScreenList
        item { DescriptionText(spec, stringResource(R.string.actions_trust)) }
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.actions_token_title),
                onLogin,
                icon = Icons.Rounded.Key,
                description = stringResource(R.string.actions_token_optional),
            )
        }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(R.string.actions_repo),
                source.repo,
                { viewModel.edit(source.copy(repo = it.trim())) },
                icon = Icons.Rounded.Language,
                keyboardType = KeyboardType.Uri,
            )
        }
        lazySegmentedColumn(ActionsSourceField.entries, { it.name }) { field ->
            SettingsJumpPageWidget(
                spec,
                stringResource(field.label),
                { onOpen(Route.ActionsChoice(field)) },
                icon = field.icon,
                enabled = source.repo.isNotBlank() && (field != ActionsSourceField.Artifact || source.workflow.isNotBlank() && source.ref.isNotBlank()),
                description = when (field) {
                    ActionsSourceField.Workflow -> source.workflow
                    ActionsSourceField.Branch -> source.ref
                    ActionsSourceField.Artifact -> source.artifact
                }.ifBlank { null },
            )
        }
        if (state.artifactMayChange) item { NameWarning(spec) }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(R.string.actions_inner),
                source.inner,
                { viewModel.edit(source.copy(inner = it)) },
                icon = Icons.Rounded.FolderZip,
            )
        }
        if (state.innerMayChange) item { NameWarning(spec) }
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(R.string.actions_events),
                { onOpen(Route.ActionsEvents) },
                icon = Icons.Rounded.Bolt,
                description = source.events.sorted().joinToString(", ").ifBlank { null },
            )
        }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(R.string.actions_fallback),
                source.fallback,
                { viewModel.edit(source.copy(fallback = it)) },
            )
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.NameWarning(spec: TransformationSpec) {
    InfoCard(spec, containerColor = MaterialTheme.colorScheme.errorContainer) {
        Text(
            stringResource(R.string.actions_name_warning),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ActionsChoicePage(viewModel: ActionsSourceViewModel, field: ActionsSourceField, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val source = state.source
    val (value, names) = when (field) {
        ActionsSourceField.Workflow -> source.workflow to state.workflows
        ActionsSourceField.Branch -> source.ref to state.refs
        ActionsSourceField.Artifact -> source.artifact to state.artifacts
    }
    val edit: (String) -> Unit = {
        viewModel.edit(
            when (field) {
                ActionsSourceField.Workflow -> source.copy(workflow = it.trim())
                ActionsSourceField.Branch -> source.copy(ref = it.trim())
                ActionsSourceField.Artifact -> source.copy(artifact = it)
            },
        )
    }
    LaunchedEffect(viewModel) { if (names.isEmpty()) viewModel.discover() }
    ChoicePage(
        title = stringResource(field.label),
        choices = names.distinct().map { it to it },
        selected = value,
        onBack = onBack,
        isRefreshing = state.busy,
        leadingContent = { spec ->
            // Discovery only knows exact names, so a pattern is typed here after picking one.
            item { SettingsTextFieldWidget(spec, stringResource(field.label), value, edit, icon = Icons.Rounded.Edit) }
        },
        extraContent = { spec ->
            if (field == ActionsSourceField.Artifact && names.isEmpty() && state.discoveredFor == source) {
                item { DescriptionText(spec, stringResource(R.string.actions_no_match)) }
            }
            if (names.isEmpty()) {
                item { ActionButton(spec, Icons.Rounded.Refresh, stringResource(AppR.string.wear_refresh), viewModel::discover, enabled = !state.busy) }
            }
        },
    ) {
        edit(it)
        onBack()
    }
}

@Composable
private fun ActionsEventsPage(viewModel: ActionsSourceViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val source = state.source
    var other by remember { mutableStateOf(state.otherEvents) }
    ScreenList(pageTitle = stringResource(R.string.actions_events), onBack = onBack) { spec ->
        lazySegmentedColumn(actionsEvents, { it }) { event ->
            SettingsSwitchWidget(
                spec,
                event,
                event in source.events,
                { checked -> viewModel.edit(source.copy(events = if (checked) source.events + event else source.events - event)) },
            )
        }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(R.string.actions_other_events),
                other,
                {
                    other = it
                    viewModel.setOtherEvents(it)
                },
                icon = Icons.Rounded.Edit,
            )
        }
    }
}
