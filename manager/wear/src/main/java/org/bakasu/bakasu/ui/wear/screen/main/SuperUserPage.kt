package org.bakasu.bakasu.ui.wear.screen.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.InstalledAppGroup
import org.bakasu.bakasu.ui.component.PackageIcon
import org.bakasu.bakasu.ui.viewmodel.SuperUserListState
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiAction
import org.bakasu.bakasu.ui.viewmodel.SuperUserViewModel
import org.bakasu.bakasu.ui.wear.component.Badge
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.ErrorDialog
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun superUserListViewModel(): SuperUserViewModel {
    val viewModel = koinActivityViewModel<SuperUserViewModel>()
    LaunchedEffect(viewModel) { viewModel.dispatch(SuperUserUiAction.LoadInitialData) }
    return viewModel
}

@Composable
fun SuperUserPage(
    onAppClick: (Int, String) -> Unit,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit,
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    backToTop: Boolean = false,
    hasOperationsPanel: Boolean = false,
) {
    val viewModel = superUserListViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val loading = state.listState == SuperUserListState.LOADING
    val onRetry = { viewModel.dispatch(SuperUserUiAction.Refresh) }
    val error = state.listFailure?.let { stringResource(it.resId) }
    ScreenList(
        pageTitle = stringResource(R.string.superuser),
        onConfirm = onRetry.takeIf { error != null },
        confirmIcon = Icons.Rounded.Refresh,
        confirmLabel = stringResource(R.string.network_retry),
        isLoading = loading, isRefreshing = state.isRefreshing && !loading,
        onBack = onBack, onOpenPanel = onOpenPanel, panelLabel = stringResource(AppR.string.wear_operations),
        hasOperationsPanel = hasOperationsPanel,
        listState = listState, backToTop = backToTop,
    ) { spec ->
        if (error != null) item { LoadFailureContent(spec, title = error) }
        if (state.listState == SuperUserListState.NO_MATCHES) {
            item {
                EmptyState(spec, Icons.Rounded.Archive, stringResource(R.string.no_apps_found))
            }
        }
        items(state.appGroupList, key = { it.listKey }) { group ->
            AppItem(spec, group, onAppClick, group.uid in state.managerUids)
        }
    }
}

@Composable
fun TransformingLazyColumnItemScope.AppItem(
    spec: TransformationSpec,
    group: InstalledAppGroup,
    onAppClick: (Int, String) -> Unit,
    isManager: Boolean = false,
) {
    val labels = buildList {
        if (group.allowSu) {
            add(AppR.string.wear_badge_root)
        } else if (group.shouldUmount) {
            add(AppR.string.wear_badge_umount)
        }
        if (group.hasCustomProfile) {
            add(AppR.string.wear_badge_custom)
        } else if (!group.allowSu) {
            add(AppR.string.wear_badge_default)
        }
        if (isManager) add(AppR.string.wear_badge_manager)
    }
    SettingsJumpPageWidget(
        spec = spec,
        title = group.mainApp.label,
        onClick = { onAppClick(group.uid, group.profileKey) },
        colors = if (group.allowSu) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
        largeIcon = true,
        iconContent = {
            PackageIcon(
                packageName = if (group.isWebViewZygote) "android" else group.mainApp.packageName,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.LargeIconSize),
            )
        },
        secondaryLabelContent = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                labels.forEach { label ->
                    val colors = MaterialTheme.colorScheme
                    val (container, content) = when (label) {
                        AppR.string.wear_badge_root -> colors.primary to colors.onPrimary
                        AppR.string.wear_badge_default -> colors.primaryContainer to colors.onPrimaryContainer
                        AppR.string.wear_badge_umount -> colors.secondaryContainer to colors.onSecondaryContainer
                        AppR.string.wear_badge_custom -> colors.tertiaryContainer to colors.onTertiaryContainer
                        else -> colors.errorContainer to colors.onErrorContainer
                    }
                    Badge(
                        stringResource(label),
                        containerColor = container,
                        contentColor = content,
                    )
                }
            }
        },
    )
}
