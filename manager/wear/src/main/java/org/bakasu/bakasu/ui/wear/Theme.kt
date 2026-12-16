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
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.dynamiccolor.Variant
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.theme.SharedThemeConfig
import org.bakasu.bakasu.ui.viewmodel.PreferencesViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.bakasu.bakasu.ui.wear.component.Background
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.LoadingScreen
import org.bakasu.bakasu.ui.wear.component.LocalSwipeEnabled
import org.bakasu.bakasu.ui.wear.component.LocalTimeOptions
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.TimeOptions
import org.bakasu.bakasu.ui.wear.component.TimeText
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

val LocalDynamicScheme = staticCompositionLocalOf<DynamicScheme> { error("ManagerTheme is required") }

@Composable
fun themeSeedColor(config: SharedThemeConfig): Int = when {
    config.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> colorResource(android.R.color.system_accent1_500).toArgb()
    config.useDynamicColor -> config.monetCompatSeedColor
    else -> config.seedColor
}

@Composable
fun ManagerTheme(content: @Composable () -> Unit) {
    val config = koinInject<SharedThemeConfig>()
    val viewModel = koinViewModel<SettingsViewModel>()
    val settings by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by koinViewModel<PreferencesViewModel>().state.collectAsStateWithLifecycle()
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
    val seed = themeSeedColor(config)
    val style = config.dynamicPaletteStyle
    val colorSpec = config.dynamicColorSpec
    val scheme = remember(seed, style, colorSpec) {
        style.createScheme(Hct.fromInt(seed), true, 0.0, colorSpec, DynamicScheme.Platform.WATCH)
    }
    val colors = remember(scheme) { scheme.themeColors() }
    CompositionLocalProvider(
        LocalDynamicScheme provides scheme,
        LocalDensity provides density,
        LocalConfiguration provides configuration,
        LocalSwipeEnabled provides settings.enableSwipeDismiss,
        LocalTimeOptions provides TimeOptions(preferences.timeDisplay, preferences.immersiveTime),
        LocalHapticFeedback provides haptics,
    ) {
        MaterialTheme(colorScheme = colors, typography = managerTypography(config.isHighContrastMode), motionScheme = MotionScheme.expressive()) {
            Background { content() }
        }
    }
}

private fun DynamicScheme.themeColors(): ColorScheme {
    val useFixedColors = specVersion == ColorSpec.SpecVersion.SPEC_2021
    val surface = Hct.fromInt(surfaceContainer)
    val seedChroma = (sourceColorHct.chroma / 3).coerceAtMost(24.0)
    val surfaces = TonalPalette.fromHueAndChroma(
        surface.hue,
        if (variant == Variant.MONOCHROME) surface.chroma else maxOf(surface.chroma, seedChroma),
    )
    return ColorScheme(
        primary = Color(if (useFixedColors) primaryFixed else primary),
        primaryDim = Color(primaryDim ?: primaryFixedDim),
        primaryContainer = Color(primaryContainer),
        onPrimary = Color(if (useFixedColors) onPrimaryFixed else onPrimary),
        onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(if (useFixedColors) secondaryFixed else secondary),
        secondaryDim = Color(secondaryDim ?: secondaryFixedDim),
        secondaryContainer = Color(secondaryContainer),
        onSecondary = Color(if (useFixedColors) onSecondaryFixed else onSecondary),
        onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(if (useFixedColors) tertiaryFixed else tertiary),
        tertiaryDim = Color(tertiaryDim ?: tertiaryFixedDim),
        tertiaryContainer = Color(tertiaryContainer),
        onTertiary = Color(if (useFixedColors) onTertiaryFixed else onTertiary),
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
        errorDim = Color(errorDim ?: Hct.fromInt(errorContainer).withTone(68.0).toInt()),
        errorContainer = Color(errorContainer),
        onError = Color(onError),
        onErrorContainer = Color(onErrorContainer),
    )
}

@Composable
fun StartupStatus(error: String? = null) {
    AppScaffold(timeText = { TimeText() }, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
        if (error == null) {
            LoadingScreen()
        } else {
            ScreenList { spec ->
                item { PageHeader(spec, stringResource(R.string.app_name)) }
                item { LoadFailureContent(spec, error) }
            }
        }
    }
}

@Composable
private fun managerTypography(highContrast: Boolean): androidx.wear.compose.material3.Typography {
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
