package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.usecase.LoadModuleIconUseCase
import org.koin.compose.koinInject

@Composable
fun CatalogModuleIcon(module: CatalogModule, size: Dp = 24.dp) {
    CatalogModuleIcon(module.iconUrl?.takeIf { it.isNotBlank() } ?: module.registryMetadata?.iconUrl, module.repositoryUrl.takeIf { module.registryMetadata != null }, size)
}

@Composable
fun CatalogModuleIcon(
    url: String?,
    origin: String?,
    size: Dp = 24.dp,
    fallbackContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    fallbackContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val bitmap = if (url.isNullOrBlank()) {
        null
    } else {
        key(url, origin) {
            val loadIcon = koinInject<LoadModuleIconUseCase>()
            produceState(loadIcon.cached(url, origin)) {
                if (value == null) value = loadIcon(url, origin)
            }.value
        }
    }
    val background = if (bitmap == null) fallbackContainerColor else MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier = Modifier.size(size).background(background, RoundedCornerShape(size * (18f / 52f))),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap == null) {
            Icon(Icons.Rounded.Extension, null, Modifier.size(size * 0.55f), tint = fallbackContentColor)
        } else {
            Image(bitmap.asImageBitmap(), null, Modifier.size(size * 0.8f), contentScale = ContentScale.Fit)
        }
    }
}
