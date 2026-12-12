package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.RepositoryApiType
import org.bakasu.bakasu.domain.model.RepositoryFailure
import org.bakasu.bakasu.ui.viewmodel.RepositorySourcesViewModel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearDetailField
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearErrorDialog
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearModuleInfoCard
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.WearTimeText
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.viewmodel.koinViewModel

@Composable
private fun wearRepositoryError(failure: RepositoryFailure?): String? {
    if (failure == null) return null
    val reason = stringResource(failure.reason.error)
    return failure.httpStatus?.let { stringResource(R.string.repo_error_http, reason, it) } ?: reason
}

@Composable
internal fun WearRepositorySourcesPage(onBack: () -> Unit, onAdd: () -> Unit, onSource: (String) -> Unit) {
    val viewModel = koinViewModel<RepositorySourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    WearErrorDialog(wearRepositoryError(state.error), viewModel::clearError)
    val sources = state.sources
    WearList(onBack = onBack, isBusy = state.busy, onConfirm = onAdd, confirmLabel = stringResource(R.string.repo_add_repository), confirmIcon = Icons.Rounded.Add, confirmEnabled = !state.busy) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.repo_manage)) }
        if (sources.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Cloud, stringResource(R.string.search_no_any_match)) }
        LazySegmentedColumn(sources, { it.url }) { source ->
            WearSettingsJumpPageWidget(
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
internal fun WearRepositorySourcePage(url: String, selectedUrl: String?, onBack: () -> Unit, onSelect: (String) -> Unit) {
    val viewModel = koinViewModel<RepositorySourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val source = state.sources.firstOrNull { it.url == url }
    WearErrorDialog(wearRepositoryError(state.error), viewModel::clearError)
    LaunchedEffect(source) { if (source == null) onBack() }
    if (source == null) return
    var name by rememberSaveable(source.url, source.customName) { mutableStateOf(source.customName) }
    val renaming = !source.isBuiltIn && name != source.customName
    val remove = rememberWearConfirmDialog(
        stringResource(R.string.repo_remove),
        stringResource(R.string.repo_remove_message, source.displayName) + "\n\n" + source.url,
        destructive = true,
    ) { if (!source.isBuiltIn) viewModel.remove(source) }
    WearList(
        onBack = onBack,
        isBusy = state.busy,
        onConfirm = {
            if (renaming) viewModel.rename(source, name) { name = name.trim() } else onSelect(source.url)
        },
        confirmLabel = stringResource(if (renaming) R.string.app_profile_template_save else R.string.repo_select_repository),
        confirmEnabled = !state.busy && (renaming || selectedUrl != source.url),
        timeText = { WearTimeText(source.displayName) },
    ) { spec ->
        item { WearPageHeader(spec, source.displayName) }
        item { WearModuleInfoCard(spec, compact = true) { WearRepositoryDetailField(Icons.Rounded.Language, stringResource(R.string.repo_server_url), source.url) } }
        item { WearModuleInfoCard(spec, compact = true) { WearRepositoryDetailField(Icons.Rounded.Tune, stringResource(R.string.repo_api_type), stringResource(source.apiType.resId)) } }
        if (source.description.isNotBlank()) {
            item { WearModuleInfoCard(spec, compact = true) { WearRepositoryDetailField(Icons.Rounded.Description, stringResource(WearR.string.wear_description), source.description) } }
        }
        if (!source.isBuiltIn) {
            SegmentedColumn(listOf(R.string.repo_edit_name, R.string.repo_remove), { it }) { action ->
                if (action == R.string.repo_edit_name) {
                    WearSettingsTextFieldWidget(
                        spec,
                        stringResource(R.string.repo_display_name),
                        name,
                        { name = it.take(100) },
                        icon = Icons.Rounded.Edit,
                        enabled = !state.busy,
                        placeholder = source.displayName,
                    )
                    return@SegmentedColumn
                }
                WearSettingsJumpPageWidget(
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
private fun WearRepositoryDetailField(icon: ImageVector, label: String, value: String) {
    WearDetailField(label, value, iconAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    }
}

@Composable
internal fun WearAddRepositoryPage(onBack: () -> Unit) {
    val viewModel = koinViewModel<RepositorySourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.AddRepository)
    WearErrorDialog(wearRepositoryError(state.error), viewModel::clearError)
    LaunchedEffect(state.added?.url) {
        if (state.added != null) {
            viewModel.consumeAdded()
            onBack()
        }
    }
    WearSubNavigation(navigator) { route ->
        if (route != WearRoute.AddRepository) {
            WearChoicePage(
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
            WearList(
                pageTitle = stringResource(R.string.repo_add_repository),
                onBack = onBack,
                isBusy = state.busy,
                isLoading = state.busy,
                onConfirm = { viewModel.add(url = state.url.trim()) },
                confirmLabel = stringResource(R.string.add),
                confirmEnabled = state.url.isNotBlank() && !state.busy,
            ) { spec ->
                SegmentedColumn(listOf(R.string.repo_server_url, R.string.repo_api_type), { it }) { field ->
                    if (field == R.string.repo_server_url) {
                        WearSettingsTextFieldWidget(
                            spec,
                            stringResource(field),
                            state.url,
                            viewModel::setUrl,
                            icon = Icons.Rounded.Language,
                            enabled = !state.busy,
                            keyboardType = KeyboardType.Uri,
                            placeholder = stringResource(WearR.string.wear_repository_url_hint),
                        )
                        return@SegmentedColumn
                    }
                    WearSettingsJumpPageWidget(
                        spec,
                        stringResource(field),
                        { navigator.open(WearRoute.RepositoryApi) },
                        icon = Icons.Rounded.Tune,
                        enabled = !state.busy,
                        description = stringResource(state.apiType.resId),
                    )
                }
            }
        }
    }
}
