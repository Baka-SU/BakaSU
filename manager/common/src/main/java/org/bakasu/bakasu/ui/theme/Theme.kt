package org.bakasu.bakasu.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.materialkolor.dynamiccolor.ColorSpec
import org.bakasu.bakasu.domain.model.PaletteStyle
import org.bakasu.bakasu.domain.model.coerceCompatibleWith
import org.koin.compose.koinInject

@Stable
open class SharedThemeConfig(
    protected val defaultSeedColor: () -> Int,
) {
    var forceDarkMode by mutableStateOf<Boolean?>(null)
    var seedColor by mutableIntStateOf(defaultSeedColor())
    var useDynamicColor by mutableStateOf(false)
    var useBuiltinMonoFont by mutableStateOf(false)
    var monetCompatSeedColor by mutableIntStateOf(defaultSeedColor())
    var dynamicColorSpec by mutableStateOf(ColorSpec.SpecVersion.SPEC_2021)
    private var paletteStyle by mutableStateOf(PaletteStyle.TonalSpot)
    var dynamicPaletteStyle: PaletteStyle
        get() = paletteStyle.coerceCompatibleWith(dynamicColorSpec)
        set(value) {
            paletteStyle = value
        }
    var isHighContrastMode by mutableStateOf(false)
}

private val BuiltinspaceFontFamily = FontFamily(
    Font(org.bakasu.bakasu.R.font.jetbrains_mono),
)

@Composable
fun monospaceFontFamily(): FontFamily {
    val themeConfig = koinInject<SharedThemeConfig>()
    return if (themeConfig.useBuiltinMonoFont) {
        BuiltinspaceFontFamily
    } else {
        FontFamily.Monospace
    }
}
