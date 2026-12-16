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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private enum class IconBackdrop(val color: Color?) {
    Surface(null),
    White(Color.White),
    Black(Color.Black),
}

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
    val frame = Modifier.size(size)
    val shape = RoundedCornerShape(size * (18f / 52f))
    val backdrop = remember(bitmap) {
        val icon = bitmap ?: return@remember IconBackdrop.Surface
        // A real transparent backing clears >= 10% of pixels at alpha <= 16; rounded corners or anti-aliased edges stay below.
        val clearAlpha = 16
        val clearRatio = 0.1
        // Measure content luminance only above alpha 32, weighted by coverage; Rec. 709 luma >= 0.5 means a light icon.
        val contentAlpha = 32
        val lightLuminance = 0.5
        val pixels = IntArray(icon.width * icon.height)
        icon.getPixels(pixels, 0, icon.width, 0, 0, icon.width, icon.height)
        var clearPixels = 0
        var luminanceWeight = 0.0
        var luminanceTotal = 0.0
        for (pixel in pixels) {
            val alpha = pixel ushr 24
            if (alpha <= clearAlpha) clearPixels++
            if (alpha < contentAlpha) continue
            val weight = alpha / 255.0
            val red = (pixel shr 16) and 0xFF
            val green = (pixel shr 8) and 0xFF
            val blue = pixel and 0xFF
            luminanceWeight += weight
            luminanceTotal += weight * (red * 0.2126 + green * 0.7152 + blue * 0.0722) / 255.0
        }
        when {
            clearPixels.toDouble() / pixels.size < clearRatio || luminanceWeight == 0.0 -> IconBackdrop.Surface
            luminanceTotal / luminanceWeight >= lightLuminance -> IconBackdrop.Black
            else -> IconBackdrop.White
        }
    }
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            null,
            frame.clip(shape).background(backdrop.color ?: MaterialTheme.colorScheme.surfaceContainerHigh),
            contentScale = ContentScale.Crop,
        )
        return
    }
    Box(
        modifier = frame.background(fallbackContainerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Extension, null, Modifier.size(size * 0.55f), tint = fallbackContentColor)
    }
}
