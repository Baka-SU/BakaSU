package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.RepositoryApiType
import org.bakasu.bakasu.domain.model.RepositoryFailure
import org.bakasu.bakasu.ui.viewmodel.RepositorySourcesViewModel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.ErrorDialog
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.ModuleInfoCard
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.TimeText
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

@Composable
private fun repositoryError(failure: RepositoryFailure?): String? {
    if (failure == null) return null
    val reason = stringResource(failure.reason.error)
    return failure.httpStatus?.let { stringResource(R.string.repo_error_http, reason, it) } ?: reason
}

@Composable
fun RepositorySourcesPage(onBack: () -> Unit, onAdd: () -> Unit, onSource: (String) -> Unit) {
    val viewModel = koinViewModel<RepositorySourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    ErrorDialog(repositoryError(state.error), viewModel::clearError)
    val sources = state.sources
    ScreenList(onBack = onBack, isBusy = state.busy, onConfirm = onAdd, confirmLabel = stringResource(R.string.repo_add_repository), confirmIcon = Icons.Rounded.Add, confirmEnabled = !state.busy) { spec ->
        item { PageHeader(spec, stringResource(R.string.repo_manage)) }
        if (sources.isEmpty()) item { EmptyState(spec, Icons.Rounded.Cloud, stringResource(R.string.search_no_any_match)) }
        lazySegmentedColumn(sources, { it.url }) { source ->
            SettingsJumpPageWidget(
                spec,
                source.displayName,
                { onSource(source.url) },
                icon = Icons.Rounded.Cloud,
                description = listOfNotNull(
                    if (source.isBuiltIn) stringResource(R.string.repo_built_in) else source.url,
                    source.moduleCount?.let { pluralStringResource(R.plurals.repo_module_count, it, it) },
                ).joinToString(" · "),
            )
        }
    }
}

@Composable
fun RepositorySourcePage(url: String, selectedUrl: String?, onBack: () -> Unit, onSelect: (String) -> Unit) {
    val viewModel = koinViewModel<RepositorySourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val source = state.sources.firstOrNull { it.url == url }
    ErrorDialog(repositoryError(state.error), viewModel::clearError)
    LaunchedEffect(source) { if (source == null) onBack() }
    if (source == null) return
    var name by rememberSaveable(source.url, source.customName) { mutableStateOf(source.customName) }
    val renaming = !source.isBuiltIn && name != source.customName
    val remove = rememberConfirmDialog(
        stringResource(R.string.repo_remove),
        stringResource(R.string.repo_remove_message, source.displayName) + "\n\n" + source.url,
        destructive = true,
    ) { if (!source.isBuiltIn) viewModel.remove(source) }
    ScreenList(
        onBack = onBack,
        isBusy = state.busy,
        onConfirm = {
            if (renaming) viewModel.rename(source, name) { name = name.trim() } else onSelect(source.url)
        },
        confirmLabel = stringResource(if (renaming) R.string.app_profile_template_save else R.string.repo_select_repository),
        confirmEnabled = !state.busy && (renaming || selectedUrl != source.url),
        timeText = { TimeText(source.displayName) },
    ) { spec ->
        item { PageHeader(spec, source.displayName) }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Language, stringResource(R.string.repo_server_url), source.url) } }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Tune, stringResource(R.string.repo_api_type), stringResource(source.apiType.resId)) } }
        if (source.description.isNotBlank()) {
            item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Description, stringResource(AppR.string.wear_description), source.description) } }
        }
        if (!source.isBuiltIn) {
            lazySegmentedColumn(listOf(R.string.repo_edit_name, R.string.repo_remove), { it }) { action ->
                if (action == R.string.repo_edit_name) {
                    SettingsTextFieldWidget(
                        spec,
                        stringResource(R.string.repo_display_name),
                        name,
                        { name = it },
                        inputTransformation = { if (length > 100) replace(100, length, "") },
                        icon = Icons.Rounded.Edit,
                        enabled = !state.busy,
                        placeholder = source.displayName,
                    )
                    return@lazySegmentedColumn
                }
                SettingsJumpPageWidget(
                    spec,
                    stringResource(action),
                    remove::show,
                    icon = Icons.Rounded.Delete,
                    enabled = !state.busy,
                )
            }
        }
    }
}

@Composable
fun AddRepositoryPage(onBack: () -> Unit) {
    val viewModel = koinViewModel<RepositorySourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.AddRepository)
    ErrorDialog(repositoryError(state.error), viewModel::clearError)
    LaunchedEffect(state.added?.url) {
        if (state.added != null) {
            viewModel.consumeAdded()
            onBack()
        }
    }
    SubNavigation(navigator) { route ->
        if (route != Route.AddRepository) {
            ChoicePage(
                title = stringResource(R.string.repo_api_type),
                choices = RepositoryApiType.entries.map { it.name to stringResource(it.resId) },
                selected = state.apiType.name,
                onBack = { navigator.back() },
                enabled = !state.busy,
                icon = { Icons.Rounded.Cloud },
            ) {
                viewModel.setApiType(RepositoryApiType.valueOf(it))
                navigator.back()
            }
        } else {
            ScreenList(
                pageTitle = stringResource(R.string.repo_add_repository),
                onBack = onBack,
                isBusy = state.busy,
                isLoading = state.busy,
                onConfirm = { viewModel.add(url = state.url.trim()) },
                confirmLabel = stringResource(R.string.add),
                confirmEnabled = state.url.isNotBlank() && !state.busy,
            ) { spec ->
                lazySegmentedColumn(listOf(R.string.repo_server_url, R.string.repo_api_type), { it }) { field ->
                    if (field == R.string.repo_server_url) {
                        SettingsTextFieldWidget(
                            spec,
                            stringResource(field),
                            state.url,
                            viewModel::setUrl,
                            icon = Icons.Rounded.Language,
                            enabled = !state.busy,
                            keyboardType = KeyboardType.Uri,
                            placeholder = stringResource(AppR.string.wear_repository_url_hint),
                        )
                        return@lazySegmentedColumn
                    }
                    SettingsJumpPageWidget(
                        spec,
                        stringResource(field),
                        { navigator.open(Route.RepositoryApi) },
                        icon = Icons.Rounded.Tune,
                        enabled = !state.busy,
                        description = stringResource(state.apiType.resId),
                    )
                }
            }
        }
    }
}
