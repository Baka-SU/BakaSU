package org.bakasu.bakasu.ui.webui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp

/**
 * @author rifsxd
 * @date 2025/6/2.
 */
@Composable
internal fun MonetColorsProvider.getColorsCss(colorScheme: ColorScheme = MaterialTheme.colorScheme): String = remember(colorScheme) {
    val colors = mapOf(
        "primary" to colorScheme.primary,
        "onPrimary" to colorScheme.onPrimary,
        "primaryContainer" to colorScheme.primaryContainer,
        "onPrimaryContainer" to colorScheme.onPrimaryContainer,
        "inversePrimary" to colorScheme.inversePrimary,
        "secondary" to colorScheme.secondary,
        "onSecondary" to colorScheme.onSecondary,
        "secondaryContainer" to colorScheme.secondaryContainer,
        "onSecondaryContainer" to colorScheme.onSecondaryContainer,
        "tertiary" to colorScheme.tertiary,
        "onTertiary" to colorScheme.onTertiary,
        "tertiaryContainer" to colorScheme.tertiaryContainer,
        "onTertiaryContainer" to colorScheme.onTertiaryContainer,
        "background" to colorScheme.background,
        "onBackground" to colorScheme.onBackground,
        "surface" to colorScheme.surface,
        "tonalSurface" to colorScheme.surfaceColorAtElevation(1.dp),
        "onSurface" to colorScheme.onSurface,
        "surfaceVariant" to colorScheme.surfaceVariant,
        "onSurfaceVariant" to colorScheme.onSurfaceVariant,
        "surfaceTint" to colorScheme.surfaceTint,
        "inverseSurface" to colorScheme.inverseSurface,
        "inverseOnSurface" to colorScheme.inverseOnSurface,
        "error" to colorScheme.error,
        "onError" to colorScheme.onError,
        "errorContainer" to colorScheme.errorContainer,
        "onErrorContainer" to colorScheme.onErrorContainer,
        "outline" to colorScheme.outline,
        "outlineVariant" to colorScheme.outlineVariant,
        "scrim" to colorScheme.scrim,
        "surfaceBright" to colorScheme.surfaceBright,
        "surfaceDim" to colorScheme.surfaceDim,
        "surfaceContainer" to colorScheme.surfaceContainer,
        "surfaceContainerHigh" to colorScheme.surfaceContainerHigh,
        "surfaceContainerHighest" to colorScheme.surfaceContainerHighest,
        "surfaceContainerLow" to colorScheme.surfaceContainerLow,
        "surfaceContainerLowest" to colorScheme.surfaceContainerLowest,
    )
    getColorsCss(colors)
}
