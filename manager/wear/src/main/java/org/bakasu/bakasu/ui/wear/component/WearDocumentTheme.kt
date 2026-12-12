package org.bakasu.bakasu.ui.wear.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material3.MaterialTheme
import org.bakasu.bakasu.domain.usecase.OpenWearExternalLinkUseCase
import org.bakasu.bakasu.ui.component.markdown.DocumentPalette
import org.bakasu.bakasu.ui.component.markdown.LocalDocumentDark
import org.bakasu.bakasu.ui.component.markdown.LocalDocumentPalette
import org.bakasu.bakasu.ui.component.markdown.LocalDocumentTextScale
import org.bakasu.bakasu.wear.R
import org.koin.compose.koinInject

/** Keeps native documents in the Wear palette, typography and existing safe link path. */
@Composable
fun WearDocumentTheme(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val toast = LocalWearToast.current
    val openExternal = koinInject<OpenWearExternalLinkUseCase>()
    val failedMessage = stringResource(R.string.wear_browser_load_failed)
    val uriHandler = remember(openExternal, toast, failedMessage) {
        object : UriHandler {
            override fun openUri(uri: String) {
                openExternal(uri).onFailure { toast.show(failedMessage) }
            }
        }
    }
    CompositionLocalProvider(
        LocalUriHandler provides uriHandler,
        LocalDocumentDark provides true,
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
        content = content,
    )
}
