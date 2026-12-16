package org.bakasu.bakasu.ui.wear.screen.settings

import android.os.Build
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
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlin.math.abs
import kotlin.math.roundToInt
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.Preference
import org.bakasu.bakasu.domain.model.AnimationSpeed
import org.bakasu.bakasu.ui.theme.SharedThemeConfig
import org.bakasu.bakasu.ui.util.colorSpecLabel
import org.bakasu.bakasu.ui.util.paletteLabel
import org.bakasu.bakasu.ui.viewmodel.PreferencesViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.SelectionType
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScaledItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.SliderCard
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.screen.module.screenShapeLabel
import org.bakasu.bakasu.ui.wear.screen.module.timeDisplayLabel
import org.bakasu.bakasu.ui.wear.themeSeedColor
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

private fun Int.toHex() = "#%06X".format(this and 0xFFFFFF)

fun Int.toColorHsv() = FloatArray(3).also { android.graphics.Color.colorToHSV(this, it) }

@Composable
fun ColorPage(state: SettingsUiState, onBack: () -> Unit, onAction: (SettingsUiAction) -> Unit, onOpen: (Route) -> Unit) {
    val config = koinInject<SharedThemeConfig>()
    val resources = LocalResources.current
    val swatches = remember(resources) {
        resources.obtainTypedArray(AppR.array.wear_theme_swatches).run {
            try {
                List(length()) { getColor(it, 0) }
            } finally {
                recycle()
            }
        }
    }
    val round = LocalConfiguration.current.isScreenRound
    val manualColorExpansion = colorExpansion(state.useDynamicColor)
    val hex = themeSeedColor(config).toHex()
    Box(Modifier.fillMaxSize()) {
        val columns = 3
        ScreenList(onBack = onBack, itemSpacing = 0.dp) { spec ->
            item { PageHeader(spec, stringResource(R.string.theme_color)) }
            item {
                ColorPageItem(spec) { itemSpec ->
                    SettingsSwitchWidget(
                        itemSpec,
                        stringResource(R.string.dynamic_color_title),
                        state.useDynamicColor,
                        { onAction(SettingsUiAction.SetDynamicColor(it)) },
                        icon = Icons.Rounded.Palette,
                        secondaryLabel = stringResource(R.string.dynamic_color_summary),
                    )
                }
            }
            lazySegmentedColumn(listOf(SelectionType.Palette, SelectionType.ColorSpec), { it.name }) { selection ->
                ColorPageItem(spec) { itemSpec ->
                    SettingsJumpPageWidget(
                        itemSpec,
                        stringResource(selection.title),
                        { onOpen(Route.Selection(selection)) },
                        icon = selection.displayIcon,
                        description = if (selection == SelectionType.Palette) paletteLabel(state.dynamicPaletteStyle) else colorSpecLabel(state.dynamicColorSpec),
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item {
                    ColorPageItem(spec) { itemSpec ->
                        SettingsSwitchWidget(
                            itemSpec,
                            stringResource(R.string.settings_custom_enable_high_contrast),
                            config.isHighContrastMode,
                            { onAction(SettingsUiAction.SetHighContrast(it)) },
                            icon = Icons.Rounded.Contrast,
                            secondaryLabel = stringResource(R.string.settings_custom_enable_high_contrast_summary),
                        )
                    }
                }
            }
            if (manualColorExpansion > 0f) {
                item(key = "manual-color-header") { ColorPageItem(spec, manualColorExpansion) { itemSpec -> SectionHeader(itemSpec, stringResource(R.string.choose_theme_color)) } }
                swatches.chunked(columns).forEachIndexed { index, row ->
                    item(key = "swatches-$index") {
                        ColorPageItem(spec, manualColorExpansion) { itemSpec ->
                            ScaledItem(
                                transformationSpec = itemSpec,
                                content = {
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
                                },
                            )
                        }
                    }
                }
                item(key = "custom-color-header") { ColorPageItem(spec, manualColorExpansion) { itemSpec -> SectionHeader(itemSpec, stringResource(AppR.string.wear_custom_color)) } }
                item(key = "custom-color") { ColorPageItem(spec, manualColorExpansion) { itemSpec -> HexColorButton(itemSpec, hex) { onOpen(Route.CustomColor) } } }
            }
            if (!round) item(key = "color-footer-gap") { Spacer(Modifier.height(4.dp)) }
        }
    }
}

@Composable
private fun colorExpansion(useDynamicColor: Boolean, reduceMotion: Boolean = LocalReduceMotion.current): Float {
    val expansion by animateFloatAsState(
        targetValue = if (useDynamicColor) 0f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(240),
    )
    return expansion
}

@Composable
private fun TransformingLazyColumnItemScope.ColorPageItem(
    spec: TransformationSpec,
    expansion: Float = 1f,
    content: @Composable (TransformationSpec) -> Unit,
) {
    val spacing = with(LocalDensity.current) { 4.dp.roundToPx() }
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
    SettingsJumpPageWidget(
        spec = spec,
        title = hex,
        onClick = onClick,
        description = stringResource(AppR.string.wear_color_hex),
        iconContent = {
            Box(Modifier.size(ButtonDefaults.IconSize).background(Color(hex.toColorInt()), CircleShape))
        },
    )
}

@Composable
fun DpiPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onAction: (SettingsUiAction) -> Unit,
    onOpen: (Route) -> Unit,
) {
    val preferenceViewModel = koinActivityViewModel<PreferencesViewModel>()
    val preferences by preferenceViewModel.state.collectAsStateWithLifecycle()
    val systemDpi = state.systemDpi.coerceAtLeast(1)
    val pending = (state.tempDpi.toFloat() / systemDpi).coerceIn(0.75f, 1.5f)
    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_display_touch)) }
        lazySegmentedColumn(listOf(SelectionType.TimeDisplay, SelectionType.Language), { it }) { selection ->
            SettingsJumpPageWidget(
                spec,
                stringResource(selection.title),
                { onOpen(Route.Selection(selection)) },
                icon = selection.displayIcon,
                description = when (selection) {
                    SelectionType.TimeDisplay -> timeDisplayLabel(preferences.timeDisplay)
                    else -> state.currentAppLocale?.let { it.getDisplayName(it) } ?: stringResource(R.string.language_system_default)
                },
            )
        }
        item {
            val preset = AnimationSpeed.entries.minBy { abs(it.multiplier - state.animationSpeed) }
            SliderCard(
                spec,
                Icons.Rounded.Speed,
                stringResource(R.string.animation_speed),
                if (preset.multiplier == state.animationSpeed) {
                    stringResource(preset.shortLabel)
                } else {
                    stringResource(R.string.animation_speed_custom, state.animationSpeed)
                },
                preset.ordinal.toFloat(),
                { onAction(SettingsUiAction.SetAnimationSpeed(AnimationSpeed.entries[it.roundToInt()].multiplier)) },
                valueRange = 0f..AnimationSpeed.entries.lastIndex.toFloat(),
                steps = AnimationSpeed.entries.size - 2,
            )
        }
        item { SectionHeader(spec, stringResource(AppR.string.wear_display_screen_layout)) }
        item {
            SliderCard(
                spec,
                Icons.Rounded.FormatSize,
                stringResource(R.string.app_dpi_title),
                stringResource(AppR.string.wear_ui_scale, pending),
                pending,
                { onAction(SettingsUiAction.SetTempDpi((it * systemDpi).roundToInt())) },
                valueRange = 0.75f..1.5f,
                steps = 14,
            )
        }
        item {
            ActionButton(
                spec,
                Icons.Rounded.Check,
                stringResource(R.string.dpi_apply_settings),
                { onAction(SettingsUiAction.ApplyDpi) },
                state.tempDpi != state.currentDpi,
                colors = ButtonDefaults.buttonColors(),
            )
        }
        item {
            ActionButton(
                spec,
                Icons.Rounded.History,
                stringResource(R.string.language_system_default),
                { onAction(SettingsUiAction.SetTempDpi(systemDpi)) },
                state.tempDpi != systemDpi,
                secondaryText = stringResource(AppR.string.wear_ui_scale, 1f),
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
        item {
            SettingsJumpPageWidget(
                spec,
                stringResource(SelectionType.ScreenShape.title),
                { onOpen(Route.Selection(SelectionType.ScreenShape)) },
                icon = SelectionType.ScreenShape.displayIcon,
                description = screenShapeLabel(preferences.shape),
            )
        }
        item {
            SettingsSwitchWidget(
                spec,
                stringResource(R.string.icon_switch_title),
                state.useAltIcon,
                { onAction(SettingsUiAction.SetAlternateIcon(it)) },
                icon = Icons.Rounded.Apps,
                secondaryLabel = stringResource(R.string.icon_switch_summary),
            )
        }
        item { SectionHeader(spec, stringResource(AppR.string.wear_display_interaction)) }
        lazySegmentedColumn(
            listOf(AppR.string.wear_keep_screen_on, AppR.string.wear_long_press_haptics, AppR.string.wear_block_back_key, AppR.string.wear_disable_swipe_back),
            { it },
        ) { label ->
            val checked = when (label) {
                AppR.string.wear_long_press_haptics -> preferences.longPressHaptics
                AppR.string.wear_keep_screen_on -> preferences.keepScreenOn
                AppR.string.wear_block_back_key -> preferences.blockBackKey
                else -> !state.enableSwipeDismiss
            }
            SettingsSwitchWidget(
                spec,
                stringResource(label),
                checked,
                { value ->
                    when (label) {
                        AppR.string.wear_long_press_haptics -> preferenceViewModel.set(Preference.LongPressHaptics, value)
                        AppR.string.wear_keep_screen_on -> preferenceViewModel.set(Preference.KeepScreenOn, value)
                        AppR.string.wear_block_back_key -> preferenceViewModel.set(Preference.BlockBackKey, value)
                        AppR.string.wear_disable_swipe_back -> onAction(SettingsUiAction.SetSwipeDismiss(!value))
                    }
                },
                icon = when (label) {
                    AppR.string.wear_long_press_haptics -> Icons.Rounded.Vibration
                    AppR.string.wear_keep_screen_on -> Icons.Rounded.LightMode
                    AppR.string.wear_block_back_key -> Icons.Rounded.BackHand
                    else -> Icons.Rounded.Swipe
                },
                secondaryLabel = when (label) {
                    AppR.string.wear_block_back_key -> stringResource(AppR.string.wear_block_back_key_summary)
                    AppR.string.wear_disable_swipe_back -> stringResource(AppR.string.wear_disable_swipe_back_summary)
                    else -> null
                },
            )
        }
    }
}

@Composable
fun CustomColorPage(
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
    ScreenList(
        onBack = onBack,
        onConfirm = { onAction(SettingsUiAction.ApplyWearThemeColor(color)) },
        confirmLabel = stringResource(R.string.confirm),
        confirmEnabled = valid && !state.applyingThemeColor,
    ) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_custom_color)) }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(AppR.string.wear_color_hex),
                hex,
                {
                    hex = it
                    val input = it.trim()
                    if (input.matches(hexPattern)) onHsvChange(("#" + input.removePrefix("#")).toColorInt().toColorHsv())
                },
                iconContent = { Box(Modifier.size(ButtonDefaults.IconSize).background(Color(color), CircleShape)) },
                isError = !valid,
            )
        }
        item { SliderCard(spec, Icons.Rounded.Palette, stringResource(AppR.string.wear_color_hue), "${hue.roundToInt()}°", hue, { updateSlider(floatArrayOf(it, saturation, brightness)) }, 0f..360f, 359) }
        item { SliderCard(spec, Icons.Rounded.Opacity, stringResource(AppR.string.wear_color_saturation), "${(saturation * 100).roundToInt()}%", saturation, { updateSlider(floatArrayOf(hue, it, brightness)) }, 0f..1f, 99) }
        item { SliderCard(spec, Icons.Rounded.LightMode, stringResource(AppR.string.wear_color_brightness), "${(brightness * 100).roundToInt()}%", brightness, { updateSlider(floatArrayOf(hue, saturation, it)) }, 0f..1f, 99) }
    }
}
