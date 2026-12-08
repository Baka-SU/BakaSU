package org.bakasu.bakasu.ui.wear

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.Text
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.ColorSpec2025
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import com.materialkolor.scheme.Variant
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.PaletteStyle
import org.bakasu.bakasu.ui.theme.SharedThemeConfig
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.bakasu.bakasu.ui.viewmodel.WearPreferencesViewModel
import org.bakasu.bakasu.ui.wear.component.LocalWearSwipeEnabled
import org.bakasu.bakasu.ui.wear.component.LocalWearTimeOptions
import org.bakasu.bakasu.ui.wear.component.WearBackground
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearLoadingScreen
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearTimeOptions
import org.bakasu.bakasu.ui.wear.component.WearTimeText
import org.bakasu.bakasu.ui.wear.component.WearToastHost
import org.bakasu.bakasu.ui.wear.component.WearToastState
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

internal val LocalWearDynamicScheme = staticCompositionLocalOf<DynamicScheme> { error("WearManagerTheme is required") }

@Composable
internal fun wearThemeSeedColor(config: SharedThemeConfig): Int = when {
    config.useDynamicColor && Build.VERSION.SDK_INT >= 31 -> colorResource(android.R.color.system_accent1_500).toArgb()
    config.useDynamicColor -> config.monetCompatSeedColor
    else -> config.seedColor
}

@Composable
fun WearManagerTheme(toastState: WearToastState, content: @Composable () -> Unit) {
    val config = koinInject<SharedThemeConfig>()
    val viewModel = koinViewModel<SettingsViewModel>()
    val settings by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by koinViewModel<WearPreferencesViewModel>().state.collectAsStateWithLifecycle()
    val view = LocalView.current
    DisposableEffect(view, preferences.keepScreenOn) {
        view.keepScreenOn = preferences.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    val systemHaptics = LocalHapticFeedback.current
    val haptics = remember(systemHaptics, preferences.longPressHaptics) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (preferences.longPressHaptics || hapticFeedbackType != HapticFeedbackType.LongPress) {
                    systemHaptics.performHapticFeedback(hapticFeedbackType)
                }
            }
        }
    }
    // A chosen screen shape replaces the device's round flag, which Wear Compose layouts follow.
    val systemConfiguration = LocalConfiguration.current
    val configuration = remember(systemConfiguration, preferences.shape) {
        if (preferences.shape != "round" && preferences.shape != "square") {
            systemConfiguration
        } else {
            Configuration(systemConfiguration).apply {
                screenLayout = (screenLayout and Configuration.SCREENLAYOUT_ROUND_MASK.inv()) or
                    if (preferences.shape == "round") Configuration.SCREENLAYOUT_ROUND_YES else Configuration.SCREENLAYOUT_ROUND_NO
            }
        }
    }
    val systemDensity = LocalDensity.current
    val density = remember(systemDensity, settings.dpi) {
        if (settings.dpi <= 0) {
            systemDensity
        } else {
            Density(settings.dpi / 160f, systemDensity.fontScale)
        }
    }
    val seed = wearThemeSeedColor(config)
    val style = config.dynamicPaletteStyle
    val colorSpec = config.dynamicColorSpec
    val scheme = remember(seed, style, colorSpec) {
        style.watchScheme(seed, colorSpec)
    }
    val colors = remember(scheme) { scheme.wearColors() }
    CompositionLocalProvider(
        LocalWearDynamicScheme provides scheme,
        LocalDensity provides density,
        LocalConfiguration provides configuration,
        LocalWearSwipeEnabled provides settings.enableSwipeDismiss,
        LocalWearTimeOptions provides WearTimeOptions(preferences.timeDisplay, preferences.immersiveTime),
        LocalHapticFeedback provides haptics,
    ) {
        MaterialTheme(colorScheme = colors, typography = wearTypography(config.isHighContrastMode), motionScheme = MotionScheme.expressive()) {
            // Covers content outside navigation; entries own their backgrounds during transitions.
            WearBackground {
                WearToastHost(toastState, style = preferences.toastStyle) {
                    content()
                }
            }
        }
    }
}

private fun PaletteStyle.watchScheme(seed: Int, spec: ColorSpec.SpecVersion): DynamicScheme {
    val createScheme = when (this) {
        PaletteStyle.TonalSpot -> ::SchemeTonalSpot
        PaletteStyle.Neutral -> ::SchemeNeutral
        PaletteStyle.Vibrant -> ::SchemeVibrant
        PaletteStyle.Expressive -> ::SchemeExpressive
        PaletteStyle.Rainbow -> ::SchemeRainbow
        PaletteStyle.FruitSalad -> ::SchemeFruitSalad
        PaletteStyle.Monochrome -> ::SchemeMonochrome
        PaletteStyle.Fidelity -> ::SchemeFidelity
        PaletteStyle.Content -> ::SchemeContent
    }
    return createScheme(Hct.fromInt(seed), true, 0.0, spec, DynamicScheme.Platform.WATCH)
}

private fun DynamicScheme.wearColors(): ColorScheme {
    // Only the 2025 spec defines dedicated Watch dim roles. The 2021 spec uses fixed pairs.
    val watch = if (specVersion == ColorSpec.SpecVersion.SPEC_2025) ColorSpec2025() else null
    val surface = Hct.fromInt(surfaceContainer)
    val seedChroma = (sourceColorHct.chroma / 3).coerceAtMost(24.0)
    // Keep a visible seed tint on cards without tinting monochrome palettes.
    val surfaces = TonalPalette.fromHueAndChroma(
        surface.hue,
        if (variant == Variant.MONOCHROME) surface.chroma else maxOf(surface.chroma, seedChroma),
    )
    return ColorScheme(
        primary = Color(if (watch != null) primary else primaryFixed),
        primaryDim = Color(watch?.primaryDim()?.getArgb(this) ?: primaryFixedDim),
        primaryContainer = Color(primaryContainer),
        onPrimary = Color(if (watch != null) onPrimary else onPrimaryFixed),
        onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(if (watch != null) secondary else secondaryFixed),
        secondaryDim = Color(watch?.secondaryDim()?.getArgb(this) ?: secondaryFixedDim),
        secondaryContainer = Color(secondaryContainer),
        onSecondary = Color(if (watch != null) onSecondary else onSecondaryFixed),
        onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(if (watch != null) tertiary else tertiaryFixed),
        tertiaryDim = Color(watch?.tertiaryDim()?.getArgb(this) ?: tertiaryFixedDim),
        tertiaryContainer = Color(tertiaryContainer),
        onTertiary = Color(if (watch != null) onTertiary else onTertiaryFixed),
        onTertiaryContainer = Color(onTertiaryContainer),
        surfaceContainerLow = Color(surfaces.tone(15)),
        surfaceContainer = Color(surfaces.tone(20)),
        surfaceContainerHigh = Color(surfaces.tone(30)),
        onSurface = Color(onSurface),
        onSurfaceVariant = Color(onSurfaceVariant),
        outline = Color(outline),
        outlineVariant = Color(outlineVariant),
        background = Color.Black,
        onBackground = Color(onBackground),
        error = Color(error),
        errorDim = Color(watch?.errorDim()?.getArgb(this) ?: Hct.fromInt(errorContainer).withTone(68.0).toInt()),
        errorContainer = Color(errorContainer),
        onError = Color(onError),
        onErrorContainer = Color(onErrorContainer),
    )
}

@Composable
fun WearStartupStatus(error: String? = null) {
    AppScaffold(timeText = { WearTimeText() }, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
        if (error == null) {
            WearLoadingScreen()
        } else {
            WearList { spec ->
                item { WearPageHeader(spec, stringResource(R.string.app_name)) }
                item { WearLoadFailureContent(spec, error) }
            }
        }
    }
}

@Composable
private fun wearTypography(highContrast: Boolean): androidx.wear.compose.material3.Typography {
    val original = MaterialTheme.typography
    if (!highContrast) return original
    fun TextStyle.withContrast() = copy(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(1.5f, 1.5f), 0f))
    return original.copy(
        displayLarge = original.displayLarge.withContrast(),
        displayMedium = original.displayMedium.withContrast(),
        displaySmall = original.displaySmall.withContrast(),
        titleLarge = original.titleLarge.withContrast(),
        titleMedium = original.titleMedium.withContrast(),
        titleSmall = original.titleSmall.withContrast(),
        labelLarge = original.labelLarge.withContrast(),
        labelMedium = original.labelMedium.withContrast(),
        labelSmall = original.labelSmall.withContrast(),
        bodyLarge = original.bodyLarge.withContrast(),
        bodyMedium = original.bodyMedium.withContrast(),
        bodySmall = original.bodySmall.withContrast(),
        bodyExtraSmall = original.bodyExtraSmall.withContrast(),
        numeralExtraLarge = original.numeralExtraLarge.withContrast(),
        numeralLarge = original.numeralLarge.withContrast(),
        numeralMedium = original.numeralMedium.withContrast(),
        numeralSmall = original.numeralSmall.withContrast(),
        numeralExtraSmall = original.numeralExtraSmall.withContrast(),
    )
}
