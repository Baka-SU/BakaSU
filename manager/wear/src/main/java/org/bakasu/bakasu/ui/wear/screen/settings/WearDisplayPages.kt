package org.bakasu.bakasu.ui.wear.screen.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScrollProgress
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.IconToggleButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.TransformedContainerPainterScope
import kotlin.math.roundToInt
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.theme.BackgroundManager
import org.bakasu.bakasu.ui.theme.ThemeConfig
import org.bakasu.bakasu.ui.util.colorSpecLabel
import org.bakasu.bakasu.ui.util.paletteLabel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.viewmodel.WearPreference
import org.bakasu.bakasu.ui.viewmodel.WearPreferences
import org.bakasu.bakasu.ui.viewmodel.WearPreferencesViewModel
import org.bakasu.bakasu.ui.viewmodel.resolvedToastStyle
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.WearSelection
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearItemSpacing
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearScaledItem
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.WearSliderCard
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.screen.module.screenShapeLabel
import org.bakasu.bakasu.ui.wear.screen.module.selectionIcon
import org.bakasu.bakasu.ui.wear.screen.module.timeDisplayLabel
import org.bakasu.bakasu.ui.wear.screen.module.toastDisplayLabel
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.koinInject

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

private fun Int.toHex() = "#%06X".format(this and 0xFFFFFF)

internal fun Int.toWearColorHsv() = FloatArray(3).also { android.graphics.Color.colorToHSV(this, it) }

@Composable
internal fun WearColorPage(state: SettingsUiState, seed: Int, onBack: () -> Unit, onAction: (SettingsUiAction) -> Unit, onOpen: (WearRoute) -> Unit) {
    val config = koinInject<ThemeConfig>()
    val backgrounds = koinInject<BackgroundManager>()
    val resources = LocalResources.current
    val swatches = remember(resources) {
        resources.obtainTypedArray(WearR.array.wear_theme_swatches).run {
            try {
                List(length()) { getColor(it, 0) }
            } finally {
                recycle()
            }
        }
    }
    val round = LocalConfiguration.current.isScreenRound
    val manualColorExpansion = wearColorExpansion(state.useDynamicColor)
    val hex = seed.toHex()
    Box(Modifier.fillMaxSize()) {
        val columns = 3
        WearList(onBack = onBack, itemSpacing = 0.dp) { spec ->
            item { WearPageHeader(spec, stringResource(R.string.theme_color)) }
            item {
                ColorPageItem(spec) { itemSpec ->
                    WearSettingsSwitchWidget(
                        itemSpec,
                        stringResource(R.string.dynamic_color_title),
                        state.useDynamicColor,
                        { onAction(SettingsUiAction.SetDynamicColor(it)) },
                        icon = Icons.Rounded.Palette,
                        secondaryLabel = stringResource(R.string.dynamic_color_summary),
                    )
                }
            }
            SegmentedColumn(listOf(WearSelection.Palette, WearSelection.ColorSpec), { it.name }) { selection ->
                ColorPageItem(spec) { itemSpec ->
                    WearSettingsJumpPageWidget(
                        itemSpec,
                        stringResource(if (selection == WearSelection.Palette) R.string.dynamic_palette_style else R.string.dynamic_color_spec),
                        { onOpen(WearRoute.Selection(selection)) },
                        icon = Icons.Rounded.Palette,
                        description = if (selection == WearSelection.Palette) paletteLabel(state.dynamicPaletteStyle) else colorSpecLabel(state.dynamicColorSpec),
                    )
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                item {
                    ColorPageItem(spec) { itemSpec ->
                        WearSettingsSwitchWidget(
                            itemSpec,
                            stringResource(R.string.settings_custom_enable_high_contrast),
                            config.isHighContrastMode,
                            backgrounds::saveEnableHighContrastMode,
                            icon = Icons.Rounded.Contrast,
                            secondaryLabel = stringResource(R.string.settings_custom_enable_high_contrast_summary),
                        )
                    }
                }
            }
            if (manualColorExpansion > 0f) {
                item(key = "manual-color-header") { ColorPageItem(spec, manualColorExpansion) { itemSpec -> WearSectionHeader(itemSpec, stringResource(R.string.choose_theme_color)) } }
                swatches.chunked(columns).forEachIndexed { index, row ->
                    item(key = "swatches-$index") {
                        ColorPageItem(spec, manualColorExpansion) { itemSpec ->
                            WearScaledItem(itemSpec) {
                                Row(Modifier.fillMaxWidth()) {
                                    row.forEach { value ->
                                        Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                                            ColorSwatch(Color(value), !state.useDynamicColor && config.seedColor == Color(value).toArgb()) {
                                                onAction(SettingsUiAction.SetDynamicColor(false))
                                                onAction(SettingsUiAction.SetThemeColor(Color(value).toArgb()))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "custom-color-header") { ColorPageItem(spec, manualColorExpansion) { itemSpec -> WearSectionHeader(itemSpec, stringResource(WearR.string.wear_custom_color)) } }
                item(key = "custom-color") { ColorPageItem(spec, manualColorExpansion) { itemSpec -> HexColorButton(itemSpec, hex) { onOpen(WearRoute.CustomColor) } } }
            }
            if (!round) item(key = "color-footer-gap") { Spacer(Modifier.height(WearItemSpacing)) }
        }
    }
}

@Composable
internal fun wearColorExpansion(useDynamicColor: Boolean, reduceMotion: Boolean = LocalReduceMotion.current): Float {
    val expansion by animateFloatAsState(
        targetValue = if (useDynamicColor) 0f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(240),
        label = "wear-manual-color-expansion",
    )
    return expansion
}

/** Animate drawing and list occupancy together while retaining full-content scroll coordinates. */
@Composable
private fun TransformingLazyColumnItemScope.ColorPageItem(
    spec: TransformationSpec,
    expansion: Float = 1f,
    content: @Composable (TransformationSpec) -> Unit,
) {
    val spacing = with(LocalDensity.current) { WearItemSpacing.roundToPx() }
    val reduceMotion = LocalReduceMotion.current
    val transformation = remember(spec, spacing) { ColorItemTransformation(spec, spacing) }
    Layout(
        content = { content(transformation) },
        modifier = Modifier.transformedHeight { height, scrollProgress ->
            transformation.revealedHeight(height, scrollProgress, expansion)
        }.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding).graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 0f)
            scaleY = expansion
            alpha = expansion
            clip = !reduceMotion
            val revealedHeight = transformation.revealedHeight(size.height.roundToInt(), scrollProgress, expansion) / expansion
            shape = object : Shape {
                override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rectangle(Rect(0f, 0f, size.width, revealedHeight))
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints)
        transformation.contentHeight = placeable.height
        layout(placeable.width, placeable.height + spacing) {
            placeable.placeRelative(0, spacing)
        }
    }
}

private class ColorItemTransformation(private val spec: TransformationSpec, private val spacing: Int) : TransformationSpec by spec {
    var contentHeight = 0

    fun contentProgress(progress: TransformingLazyColumnItemScrollProgress): TransformingLazyColumnItemScrollProgress {
        if (progress.isUnspecified) return progress
        val spacingFraction = (progress.bottomOffsetFraction - progress.topOffsetFraction) * spacing / (contentHeight + spacing)
        return TransformingLazyColumnItemScrollProgress(progress.topOffsetFraction + spacingFraction, progress.bottomOffsetFraction)
    }

    fun revealedHeight(height: Int, progress: TransformingLazyColumnItemScrollProgress, expansion: Float): Int = (getTransformedHeight(height - spacing, progress) * expansion).roundToInt() + (spacing * expansion).roundToInt()

    override fun getTransformedHeight(measuredHeight: Int, scrollProgress: TransformingLazyColumnItemScrollProgress): Int = spec.getTransformedHeight(measuredHeight, contentProgress(scrollProgress))

    override fun GraphicsLayerScope.applyContainerTransformation(scrollProgress: TransformingLazyColumnItemScrollProgress) {
        with(spec) { applyContainerTransformation(contentProgress(scrollProgress)) }
    }

    override fun GraphicsLayerScope.applyContentTransformation(scrollProgress: TransformingLazyColumnItemScrollProgress) {
        with(spec) { applyContentTransformation(contentProgress(scrollProgress)) }
    }

    override fun TransformedContainerPainterScope.createTransformedContainerPainter(painter: Painter, shape: Shape, border: BorderStroke?): Painter {
        val originalScope = this
        val contentScope = object : TransformedContainerPainterScope by originalScope {
            override val DrawScope.scrollProgress: TransformingLazyColumnItemScrollProgress
                get() = contentProgress(with(originalScope) { scrollProgress })
        }
        return with(spec) { with(contentScope) { createTransformedContainerPainter(painter, shape, border) } }
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onSelect: () -> Unit) {
    val contentColor = if (color.luminance() > 0.5f) Color.Black else Color.White
    IconToggleButton(
        checked = selected,
        onCheckedChange = { onSelect() },
        modifier = Modifier.fillMaxWidth(0.9f).heightIn(min = 48.dp),
        colors = IconToggleButtonDefaults.colors(
            checkedContainerColor = color,
            checkedContentColor = contentColor,
            uncheckedContainerColor = color,
            uncheckedContentColor = contentColor,
        ),
        shapes = IconToggleButtonDefaults.variantAnimatedShapes(),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
    ) {
        Icon(
            Icons.Rounded.Check,
            contentDescription = "${stringResource(R.string.theme_color)} ${color.toArgb().toHex()}",
            tint = if (selected) contentColor else Color.Transparent,
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.HexColorButton(spec: TransformationSpec, hex: String, onClick: () -> Unit) {
    WearSettingsJumpPageWidget(
        spec = spec,
        title = hex,
        onClick = onClick,
        description = stringResource(WearR.string.wear_color_hex),
        iconContent = {
            Box(Modifier.size(ButtonDefaults.IconSize).background(Color(hex.toColorInt()), CircleShape))
        },
    )
}

/** UI scale changes, including reset, remain pending until Apply. */
@Composable
internal fun WearDpiPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onAction: (SettingsUiAction) -> Unit,
    onOpen: (WearRoute) -> Unit,
    preferences: WearPreferences,
    preferenceViewModel: WearPreferencesViewModel,
) {
    val systemDpi = state.systemDpi.coerceAtLeast(1)
    val pending = (state.tempDpi.toFloat() / systemDpi).coerceIn(0.75f, 1.5f)
    WearList(onBack = onBack) { spec ->
        item { WearPageHeader(spec, stringResource(WearR.string.wear_display_touch)) }
        SegmentedColumn(listOf(WearSelection.TimeDisplay, WearSelection.ToastDisplay, WearSelection.Language), { it }) { selection ->
            WearSettingsJumpPageWidget(
                spec,
                stringResource(
                    when (selection) {
                        WearSelection.TimeDisplay -> WearR.string.wear_time_display
                        WearSelection.ToastDisplay -> WearR.string.wear_toast_display
                        else -> R.string.settings_language
                    },
                ),
                { onOpen(WearRoute.Selection(selection)) },
                icon = selectionIcon(selection, ""),
                description = when (selection) {
                    WearSelection.TimeDisplay -> timeDisplayLabel(preferences.timeDisplay)
                    WearSelection.ToastDisplay -> toastDisplayLabel(preferences.resolvedToastStyle(LocalConfiguration.current.isScreenRound))
                    else -> state.currentAppLocale?.let { it.getDisplayName(it) } ?: stringResource(R.string.language_system_default)
                },
            )
        }
        item { WearSectionHeader(spec, stringResource(WearR.string.wear_display_screen_layout)) }
        item {
            WearSliderCard(
                spec,
                Icons.Rounded.FormatSize,
                stringResource(R.string.app_dpi_title),
                stringResource(WearR.string.wear_ui_scale, pending),
                pending,
                { onAction(SettingsUiAction.SetTempDpi((it * systemDpi).roundToInt())) },
                valueRange = 0.75f..1.5f,
                steps = 14,
            )
        }
        item {
            WearActionButton(
                spec,
                Icons.Rounded.Check,
                stringResource(R.string.dpi_apply_settings),
                { onAction(SettingsUiAction.ApplyDpi) },
                state.tempDpi != state.currentDpi,
                colors = ButtonDefaults.buttonColors(),
            )
        }
        item {
            WearActionButton(
                spec,
                Icons.Rounded.History,
                stringResource(R.string.language_system_default),
                { onAction(SettingsUiAction.SetTempDpi(systemDpi)) },
                state.tempDpi != systemDpi,
                secondaryText = stringResource(WearR.string.wear_ui_scale, 1f),
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
        item {
            WearSettingsJumpPageWidget(
                spec,
                stringResource(WearR.string.wear_screen_shape),
                { onOpen(WearRoute.Selection(WearSelection.ScreenShape)) },
                icon = Icons.Rounded.AspectRatio,
                description = screenShapeLabel(preferences.shape),
            )
        }
        item {
            WearSettingsSwitchWidget(
                spec,
                stringResource(R.string.icon_switch_title),
                state.useAltIcon,
                { onAction(SettingsUiAction.SetAlternateIcon(it)) },
                icon = Icons.Rounded.Apps,
                secondaryLabel = stringResource(R.string.icon_switch_summary),
            )
        }
        item { WearSectionHeader(spec, stringResource(WearR.string.wear_display_interaction)) }
        SegmentedColumn(
            listOf(WearR.string.wear_keep_screen_on, WearR.string.wear_long_press_haptics, WearR.string.wear_block_back_key, WearR.string.wear_disable_swipe_back),
            { it },
        ) { label ->
            val checked = when (label) {
                WearR.string.wear_long_press_haptics -> preferences.longPressHaptics
                WearR.string.wear_keep_screen_on -> preferences.keepScreenOn
                WearR.string.wear_block_back_key -> preferences.blockBackKey
                else -> !state.enableSwipeDismiss
            }
            WearSettingsSwitchWidget(
                spec,
                stringResource(label),
                checked,
                { value ->
                    when (label) {
                        WearR.string.wear_long_press_haptics -> preferenceViewModel.set(WearPreference.LongPressHaptics, value)
                        WearR.string.wear_keep_screen_on -> preferenceViewModel.set(WearPreference.KeepScreenOn, value)
                        WearR.string.wear_block_back_key -> preferenceViewModel.set(WearPreference.BlockBackKey, value)
                        WearR.string.wear_disable_swipe_back -> onAction(SettingsUiAction.SetSwipeDismiss(!value))
                    }
                },
                icon = when (label) {
                    WearR.string.wear_long_press_haptics -> Icons.Rounded.Vibration
                    WearR.string.wear_keep_screen_on -> Icons.Rounded.LightMode
                    WearR.string.wear_block_back_key -> Icons.Rounded.BackHand
                    else -> Icons.Rounded.Swipe
                },
                secondaryLabel = when (label) {
                    WearR.string.wear_block_back_key -> stringResource(WearR.string.wear_block_back_key_summary)
                    WearR.string.wear_disable_swipe_back -> stringResource(WearR.string.wear_disable_swipe_back_summary)
                    else -> null
                },
            )
        }
    }
}

@Composable
internal fun WearCustomColorPage(
    hsv: FloatArray,
    state: SettingsUiState,
    onHsvChange: (FloatArray) -> Unit,
    onAction: (SettingsUiAction) -> Unit,
    onBack: () -> Unit,
) {
    val (hue, saturation, brightness) = hsv
    val color = android.graphics.Color.HSVToColor(hsv)
    var hex by rememberSaveable { mutableStateOf(color.toHex()) }
    val hexPattern = remember { Regex("#?[0-9a-fA-F]{6}") }
    val valid = hex.trim().matches(hexPattern)
    fun updateSlider(value: FloatArray) {
        hex = android.graphics.Color.HSVToColor(value).toHex()
        onHsvChange(value)
    }
    WearList(
        onBack = onBack,
        onConfirm = { onAction(SettingsUiAction.ApplyWearThemeColor(color)) },
        confirmLabel = stringResource(R.string.confirm),
        confirmEnabled = valid && !state.applyingThemeColor,
    ) { spec ->
        item { WearPageHeader(spec, stringResource(WearR.string.wear_custom_color)) }
        item {
            WearSettingsTextFieldWidget(
                spec,
                stringResource(WearR.string.wear_color_hex),
                hex,
                {
                    hex = it
                    val input = it.trim()
                    if (input.matches(hexPattern)) onHsvChange(("#" + input.removePrefix("#")).toColorInt().toWearColorHsv())
                },
                iconContent = { Box(Modifier.size(ButtonDefaults.IconSize).background(Color(color), CircleShape)) },
                isError = !valid,
            )
        }
        item { WearSliderCard(spec, Icons.Rounded.Palette, stringResource(WearR.string.wear_color_hue), "${hue.roundToInt()}°", hue, { updateSlider(floatArrayOf(it, saturation, brightness)) }, 0f..360f, 359) }
        item { WearSliderCard(spec, Icons.Rounded.Opacity, stringResource(WearR.string.wear_color_saturation), "${(saturation * 100).roundToInt()}%", saturation, { updateSlider(floatArrayOf(hue, it, brightness)) }, 0f..1f, 99) }
        item { WearSliderCard(spec, Icons.Rounded.LightMode, stringResource(WearR.string.wear_color_brightness), "${(brightness * 100).roundToInt()}%", brightness, { updateSlider(floatArrayOf(hue, saturation, it)) }, 0f..1f, 99) }
    }
}
