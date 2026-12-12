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
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.screen.main.WearAppItem
import org.bakasu.bakasu.ui.wear.screen.main.wearModuleItems

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun WearAppSearchResults(
    state: SuperUserUiState,
    onEdit: () -> Unit,
    onAppClick: (Int, String) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    val title = stringResource(R.string.search_apps)
    val error = state.listFailure?.let { stringResource(it.resId) }
    WearList(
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
                item { WearLoadFailureContent(spec, title = error) }
            }

            state.listState == SuperUserListState.NO_MATCHES -> item { WearEmptyState(spec, Icons.Rounded.SearchOff, stringResource(R.string.no_apps_found)) }
        }
        items(state.appGroupList, key = { it.listKey }) { group ->
            WearAppItem(spec, group, onAppClick, group.uid in state.managerUids)
        }
    }
}

@Composable
internal fun WearModuleSearchResults(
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
    WearList(
        listState = listState,
        onBack = onBack,
        isLoading = state.isRefreshing && state.moduleList.isEmpty(),
        isRefreshing = state.isRefreshing && state.moduleList.isNotEmpty(),
    ) { spec ->
        searchHeader(spec, title, state.search, onEdit)
        if (state.moduleList.isEmpty()) {
            item { WearEmptyState(spec, Icons.Rounded.SearchOff, stringResource(R.string.search_no_any_match)) }
        }
        wearModuleItems(state, spec, listState, moduleIcons, onModuleClick, onWebUi, onExecute, onAddShortcut)
    }
}

private fun TransformingLazyColumnScope.searchHeader(spec: TransformationSpec, title: String, query: String, onEdit: () -> Unit) {
    item { WearPageHeader(spec, title) }
    item {
        WearActionButton(spec, Icons.Rounded.Search, query, onEdit, colors = ButtonDefaults.filledTonalButtonColors())
    }
}
