package org.bakasu.bakasu.ui.wear.screen.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleShortcutType
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.viewmodel.SuperUserListState
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiState
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.screen.main.AppItem
import org.bakasu.bakasu.ui.wear.screen.main.moduleItems

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun AppSearchResults(
    state: SuperUserUiState,
    onEdit: () -> Unit,
    onAppClick: (Int, String) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    val title = stringResource(R.string.search_apps)
    val error = state.listFailure?.let { stringResource(it.resId) }
    ScreenList(
        onBack = onBack,
        onConfirm = onRetry.takeIf { error != null },
        confirmLabel = stringResource(R.string.network_retry),
        confirmIcon = Icons.Rounded.Refresh,
        confirmEnabled = !state.isRefreshing,
        isLoading = state.listState == SuperUserListState.LOADING,
        isRefreshing = state.isRefreshing && state.appGroupList.isNotEmpty(),
    ) { spec ->
        searchHeader(spec, title, state.search, onEdit)
        when {
            error != null -> {
                item { LoadFailureContent(spec, title = error) }
            }

            state.listState == SuperUserListState.NO_MATCHES -> item { EmptyState(spec, Icons.Rounded.SearchOff, stringResource(R.string.no_apps_found)) }
        }
        items(state.appGroupList, key = { it.listKey }) { group ->
            AppItem(spec, group, onAppClick, group.uid in state.managerUids)
        }
    }
}

@Composable
fun ModuleSearchResults(
    state: ModuleUiState,
    onEdit: () -> Unit,
    onModuleClick: (String) -> Unit,
    onWebUi: (InstalledModule) -> Unit,
    onExecute: (InstalledModule) -> Unit,
    onAddShortcut: (InstalledModule, ModuleShortcutType) -> Unit,
    moduleIcons: Map<String, CatalogModule>,
    onBack: () -> Unit,
) {
    val title = stringResource(R.string.search_modules)
    val listState = rememberTransformingLazyColumnState()
    ScreenList(
        listState = listState,
        onBack = onBack,
        isLoading = state.isRefreshing && state.moduleList.isEmpty(),
        isRefreshing = state.isRefreshing && state.moduleList.isNotEmpty(),
    ) { spec ->
        searchHeader(spec, title, state.search, onEdit)
        if (state.moduleList.isEmpty()) {
            item { EmptyState(spec, Icons.Rounded.SearchOff, stringResource(R.string.search_no_any_match)) }
        }
        moduleItems(state, spec, listState, moduleIcons, onModuleClick, onWebUi, onExecute, onAddShortcut)
    }
}

private fun TransformingLazyColumnScope.searchHeader(spec: TransformationSpec, title: String, query: String, onEdit: () -> Unit) {
    item { PageHeader(spec, title) }
    item {
        ActionButton(spec, Icons.Rounded.Search, query, onEdit, colors = ButtonDefaults.filledTonalButtonColors())
    }
}
