package org.bakasu.bakasu.data.theme

import android.content.Context
import android.util.TypedValue
import com.materialkolor.dynamiccolor.ColorSpec
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.domain.model.PaletteStyle
import org.bakasu.bakasu.domain.model.coerceCompatibleWith
import org.bakasu.bakasu.domain.model.supportedColorSpecs

fun Context.resolveThemePrimaryColor(): Int = TypedValue().let {
    theme.resolveAttribute(android.R.attr.colorPrimary, it, true)
    it.data
}

class ThemeRepository(
    private val settings: AppSettingsRepository,
    val defaultSeedColor: () -> Int,
) {
    fun loadHighContrastMode(): Boolean = settings.theme.value.highContrast

    fun saveHighContrastMode(enabled: Boolean) {
        settings.theme.update { it.copy(highContrast = enabled) }
    }

    fun saveThemeMode(forceDark: Boolean?) {
        val mode = when (forceDark) {
            true -> "dark"
            false -> "light"
            null -> "system"
        }
        settings.theme.update { it.copy(mode = mode) }
    }

    fun loadThemeMode(): Boolean? = when (settings.theme.value.mode) {
        "dark" -> true
        "light" -> false
        else -> null
    }

    fun saveSeedColor(seedColor: Int) {
        settings.theme.update { it.copy(seedColor = seedColor, legacyColor = null) }
    }

    fun loadSeedColor(): Int {
        val theme = settings.theme.value
        theme.seedColor?.let { return it }
        return theme.legacyColor?.let(::legacySeedColor)?.also(::saveSeedColor) ?: defaultSeedColor()
    }

    fun saveDynamicColorState(enabled: Boolean) {
        settings.theme.update { it.copy(dynamicColor = enabled) }
    }

    fun loadDynamicColorState(): Boolean = settings.theme.value.dynamicColor

    fun saveDynamicColorSpec(
        spec: ColorSpec.SpecVersion,
        currentPaletteStyle: PaletteStyle,
    ): PaletteStyle {
        val compatibleStyle = currentPaletteStyle.coerceCompatibleWith(spec)
        settings.theme.update {
            it.copy(colorSpec = spec.name, paletteStyle = if (compatibleStyle != currentPaletteStyle) compatibleStyle.name else it.paletteStyle)
        }
        return compatibleStyle
    }

    fun loadDynamicColorSpec(): ColorSpec.SpecVersion {
        val specName = settings.theme.value.colorSpec
        return supportedColorSpecs.find { it.name == specName } ?: ColorSpec.SpecVersion.SPEC_2021
    }

    fun saveDynamicPaletteStyle(
        style: PaletteStyle,
        spec: ColorSpec.SpecVersion,
    ): PaletteStyle {
        val compatibleStyle = style.coerceCompatibleWith(spec)
        settings.theme.update { it.copy(paletteStyle = compatibleStyle.name) }
        return compatibleStyle
    }

    fun loadDynamicPaletteStyle(spec: ColorSpec.SpecVersion): PaletteStyle {
        val styleName = settings.theme.value.paletteStyle
        val storedStyle = PaletteStyle.entries.find { it.name == styleName } ?: PaletteStyle.TonalSpot
        val compatibleStyle = storedStyle.coerceCompatibleWith(spec)
        if (compatibleStyle != storedStyle) {
            settings.theme.update { it.copy(paletteStyle = compatibleStyle.name) }
        }
        return compatibleStyle
    }

    private fun legacySeedColor(name: String): Int? = when (name.lowercase()) {
        "green" -> 0xFF4C662B.toInt()
        "purple" -> 0xFF7C4E7E.toInt()
        "orange" -> 0xFF8B4F24.toInt()
        "pink" -> 0xFF8C4A60.toInt()
        "gray" -> 0xFF5B5C5C.toInt()
        "yellow" -> 0xFF6D5E0F.toInt()
        else -> null
    }
}
