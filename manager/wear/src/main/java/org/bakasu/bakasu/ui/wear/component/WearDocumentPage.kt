package org.bakasu.bakasu.ui.wear.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.bakasu.bakasu.ui.component.markdown.rememberDocumentContentState

/** The list reveals offscreen blocks before the shared renderer brings the exact anchor into view. */
@Composable
internal fun WearDocumentPage(
    title: String,
    document: ModuleReadme?,
    emptyText: String,
    onBack: () -> Unit,
    loading: Boolean = false,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    val listState = rememberTransformingLazyColumnState()
    WearDocumentTheme {
        // WearList inserts one page title before the document blocks.
        val nativeDocument = rememberDocumentContentState(document) { index -> listState.scrollToItem(index + 1) }
        val hasContent = document?.content?.isNotBlank() == true
        WearList(
            pageTitle = title,
            listState = listState,
            isLoading = loading || error == null && hasContent && nativeDocument == null,
            onBack = onBack,
            backToTop = true,
            onConfirm = onRetry.takeIf { error != null },
            confirmLabel = stringResource(R.string.network_retry),
            confirmIcon = Icons.Rounded.Refresh,
            itemSpacing = 0.dp,
        ) { spec ->
            if (error != null) {
                item { WearLoadFailureContent(spec, error) }
                return@WearList
            }
            if (!hasContent) {
                item { WearEmptyState(spec, Icons.Rounded.Article, emptyText) }
                return@WearList
            }
            items(nativeDocument?.itemCount ?: 0) { index ->
                WearScaledItem(spec) {
                    nativeDocument?.Item(index, horizontalPadding = 0.dp)
                }
            }
        }
    }
}
