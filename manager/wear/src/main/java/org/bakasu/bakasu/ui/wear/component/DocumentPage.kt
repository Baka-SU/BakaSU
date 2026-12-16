package org.bakasu.bakasu.ui.wear.component

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import org.bakasu.bakasu.domain.OpenExternalLinkUseCase
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.bakasu.bakasu.ui.component.markdown.DocumentPalette
import org.bakasu.bakasu.ui.component.markdown.LocalDocumentPalette
import org.bakasu.bakasu.ui.component.markdown.LocalDocumentTextScale
import org.bakasu.bakasu.ui.component.markdown.rememberDocumentContentState
import org.bakasu.bakasu.wear.R
import org.koin.compose.koinInject

@Composable
fun DocumentPage(
    title: String,
    document: ModuleReadme?,
    emptyText: String,
    onBack: () -> Unit,
    loading: Boolean = false,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    showCard: Boolean = false,
) {
    val listState = rememberTransformingLazyColumnState()
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val openExternal = koinInject<OpenExternalLinkUseCase>()
    val failedMessage = stringResource(R.string.wear_browser_load_failed)
    val uriHandler = remember(openExternal, context, failedMessage) {
        object : UriHandler {
            override fun openUri(uri: String) {
                openExternal(uri).onFailure {
                    makeText(context, failedMessage, LENGTH_SHORT).show()
                }
            }
        }
    }
    CompositionLocalProvider(
        LocalUriHandler provides uriHandler,
        LocalDocumentTextScale provides 0.9f,
        LocalDocumentPalette provides DocumentPalette(
            MaterialTheme.typography.bodySmall.copy(color = colors.onSurface),
            colors.onSurfaceVariant,
            colors.primary,
            colors.outlineVariant,
            colors.surfaceContainerHigh,
            colors.surfaceContainerLow,
            true,
        ),
        content = {
            val nativeDocument = rememberDocumentContentState(document) { index -> listState.scrollToItem(index + 1) }
            val hasContent = document?.content?.isNotBlank() == true
            ScreenList(
                pageTitle = title,
                listState = listState,
                isLoading = loading || error == null && hasContent && nativeDocument == null,
                onBack = onBack,
                backToTop = true,
                onConfirm = onRetry.takeIf { error != null },
                confirmLabel = stringResource(org.bakasu.bakasu.R.string.network_retry),
                confirmIcon = Icons.Rounded.Refresh,
                itemSpacing = 0.dp,
            ) { spec ->
                if (error != null) {
                    item {
                        LoadFailureContent(
                            spec = spec,
                            reason = error,
                        )
                    }
                    return@ScreenList
                }
                if (!hasContent) {
                    item {
                        EmptyState(
                            transformationSpec = spec,
                            icon = Icons.AutoMirrored.Rounded.Article,
                            text = emptyText,
                        )
                    }
                    return@ScreenList
                }
                if (nativeDocument == null) return@ScreenList
                items(nativeDocument.itemCount) { index ->
                    if (showCard) {
                        InfoCard(
                            transformationSpec = spec,
                            shape = nativeDocument.cardShape(index, 12.dp),
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            nativeDocument.Item(index, horizontalPadding = 10.dp)
                        }
                    } else {
                        ScaledItem(transformationSpec = spec) {
                            nativeDocument.Item(index, horizontalPadding = 0.dp)
                        }
                    }
                }
            }
        },
    )
}
