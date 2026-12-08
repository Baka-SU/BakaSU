package org.bakasu.bakasu.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.materialkolor.dynamiccolor.ColorSpec
import java.util.Locale
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.PaletteStyle

fun Locale.settingTag(): String = when {
    this == Locale.ROOT -> "system"
    country.isEmpty() -> language
    else -> "${language}_$country"
}

@Composable
fun paletteLabel(style: PaletteStyle) = stringResource(
    when (style) {
        PaletteStyle.TonalSpot -> R.string.palette_tonal_spot
        PaletteStyle.Neutral -> R.string.palette_neutral
        PaletteStyle.Vibrant -> R.string.palette_vibrant
        PaletteStyle.Expressive -> R.string.palette_expressive
        PaletteStyle.Rainbow -> R.string.palette_rainbow
        PaletteStyle.FruitSalad -> R.string.palette_fruit_salad
        PaletteStyle.Monochrome -> R.string.palette_monochrome
        PaletteStyle.Fidelity -> R.string.palette_fidelity
        PaletteStyle.Content -> R.string.palette_content
    },
)

@Composable
fun colorSpecLabel(spec: ColorSpec.SpecVersion) = stringResource(
    when (spec) {
        ColorSpec.SpecVersion.SPEC_2021 -> R.string.color_spec_2021
        ColorSpec.SpecVersion.SPEC_2025 -> R.string.color_spec_2025
    },
)
