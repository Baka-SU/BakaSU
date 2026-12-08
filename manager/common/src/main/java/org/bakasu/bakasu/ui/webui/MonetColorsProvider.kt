package org.bakasu.bakasu.ui.webui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.materialkolor.scheme.DynamicScheme
import kotlin.math.ln

/**
 * @author rifsxd
 * @date 2025/6/2.
 */
class MonetColorsProvider {

    fun getColorsCss(scheme: DynamicScheme): String {
        val surface = Color(scheme.surface)
        val surfaceTint = Color(scheme.surfaceTint)
        // Match the 1 dp tonal elevation exported by the phone theme.
        val tonalSurface = surfaceTint.copy(alpha = (4.5f * ln(2f) + 2f) / 100f).compositeOver(surface)
        val colors = mapOf(
            "primary" to Color(scheme.primary),
            "onPrimary" to Color(scheme.onPrimary),
            "primaryContainer" to Color(scheme.primaryContainer),
            "onPrimaryContainer" to Color(scheme.onPrimaryContainer),
            "inversePrimary" to Color(scheme.inversePrimary),
            "secondary" to Color(scheme.secondary),
            "onSecondary" to Color(scheme.onSecondary),
            "secondaryContainer" to Color(scheme.secondaryContainer),
            "onSecondaryContainer" to Color(scheme.onSecondaryContainer),
            "tertiary" to Color(scheme.tertiary),
            "onTertiary" to Color(scheme.onTertiary),
            "tertiaryContainer" to Color(scheme.tertiaryContainer),
            "onTertiaryContainer" to Color(scheme.onTertiaryContainer),
            "background" to Color(scheme.background),
            "onBackground" to Color(scheme.onBackground),
            "surface" to surface,
            "tonalSurface" to tonalSurface,
            "onSurface" to Color(scheme.onSurface),
            "surfaceVariant" to Color(scheme.surfaceVariant),
            "onSurfaceVariant" to Color(scheme.onSurfaceVariant),
            "surfaceTint" to surfaceTint,
            "inverseSurface" to Color(scheme.inverseSurface),
            "inverseOnSurface" to Color(scheme.inverseOnSurface),
            "error" to Color(scheme.error),
            "onError" to Color(scheme.onError),
            "errorContainer" to Color(scheme.errorContainer),
            "onErrorContainer" to Color(scheme.onErrorContainer),
            "outline" to Color(scheme.outline),
            "outlineVariant" to Color(scheme.outlineVariant),
            "scrim" to Color(scheme.scrim),
            "surfaceBright" to Color(scheme.surfaceBright),
            "surfaceDim" to Color(scheme.surfaceDim),
            "surfaceContainer" to Color(scheme.surfaceContainer),
            "surfaceContainerHigh" to Color(scheme.surfaceContainerHigh),
            "surfaceContainerHighest" to Color(scheme.surfaceContainerHighest),
            "surfaceContainerLow" to Color(scheme.surfaceContainerLow),
            "surfaceContainerLowest" to Color(scheme.surfaceContainerLowest),
        )
        return getColorsCss(colors)
    }

    fun getColorsCss(colors: Map<String, Color>): String {
        val aliases = mapOf(
            "filledTonalButtonContentColor" to colors.getValue("onPrimaryContainer"),
            "filledTonalButtonContainerColor" to colors.getValue("secondaryContainer"),
            "filledTonalButtonDisabledContentColor" to colors.getValue("onSurfaceVariant"),
            "filledTonalButtonDisabledContainerColor" to colors.getValue("surfaceVariant"),
            "filledCardContentColor" to colors.getValue("onPrimaryContainer"),
            "filledCardContainerColor" to colors.getValue("primaryContainer"),
            "filledCardDisabledContentColor" to colors.getValue("onSurfaceVariant"),
            "filledCardDisabledContainerColor" to colors.getValue("surfaceVariant"),
        )
        return (colors + aliases).entries.joinToString(separator = "\n", prefix = ":root {\n", postfix = "\n}\n") { (role, color) ->
            "  --$role: ${color.toCssValue()};"
        }
    }

    private fun Color.toCssValue(): String {
        fun Float.toHex(): String = (this * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
        return if (alpha == 1f) {
            "#${red.toHex()}${green.toHex()}${blue.toHex()}"
        } else {
            "#${red.toHex()}${green.toHex()}${blue.toHex()}${alpha.toHex()}"
        }
    }
}
