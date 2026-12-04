package org.bakasu.bakasu.ui.wear.screen.module

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Square
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import java.util.Locale
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.availablePaletteStyles
import org.bakasu.bakasu.domain.model.supportedAppLocales
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.viewmodel.WearPreference
import org.bakasu.bakasu.ui.viewmodel.WearPreferences
import org.bakasu.bakasu.ui.viewmodel.WearPreferencesViewModel
import org.bakasu.bakasu.ui.viewmodel.resolvedToastStyle
import org.bakasu.bakasu.ui.wear.WearSelection
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun WearSelectionPage(
    selection: WearSelection,
    state: SettingsUiState,
    preferences: WearPreferences,
    preferenceViewModel: WearPreferencesViewModel,
    onBack: () -> Unit,
    onAction: (SettingsUiAction) -> Unit,
) {
    when (selection) {
        WearSelection.ToastDisplay -> WearToastSelectionPage(preferences.resolvedToastStyle(LocalConfiguration.current.isScreenRound), onBack) {
            preferenceViewModel.set(WearPreference.ToastStyle, it)
        }

        WearSelection.TimeDisplay -> WearChoicePage(
            stringResource(WearR.string.wear_time_display),
            WearPreference.TimeDisplay.options.map { it to timeDisplayLabel(it) },
            preferences.timeDisplay,
            onBack,
            extraContent = { spec ->
                item {
                    WearSettingsSwitchWidget(
                        spec,
                        stringResource(WearR.string.wear_time_immersive),
                        preferences.immersiveTime,
                        { preferenceViewModel.set(WearPreference.ImmersiveTime, it) },
                        enabled = preferences.timeDisplay != "hidden",
                        icon = Icons.Rounded.Schedule,
                        secondaryLabel = stringResource(WearR.string.wear_time_immersive_summary),
                    )
                }
            },
        ) { preferenceViewModel.set(WearPreference.TimeDisplay, it) }

        WearSelection.Palette -> WearChoicePage(
            stringResource(R.string.dynamic_palette_style),
            state.dynamicColorSpec.availablePaletteStyles().map { it.name to paletteLabel(it) },
            state.dynamicPaletteStyle.name,
            onBack,
        ) { onAction(SettingsUiAction.SetDynamicPaletteStyle(PaletteStyle.valueOf(it))) }

        WearSelection.ColorSpec -> WearChoicePage(
            stringResource(R.string.dynamic_color_spec),
            ColorSpec.SpecVersion.entries.map { it.name to colorSpecLabel(it) },
            state.dynamicColorSpec.name,
            onBack,
        ) { onAction(SettingsUiAction.SetDynamicColorSpec(ColorSpec.SpecVersion.valueOf(it))) }

        WearSelection.PickerMode -> WearChoicePage(
            stringResource(WearR.string.wear_picker_mode),
            WearPreference.Picker.options.map { it to pickerModeLabel(it) },
            preferences.picker,
            onBack,
            icon = { selectionIcon(selection, it) },
        ) { preferenceViewModel.set(WearPreference.Picker, it) }

        WearSelection.ScreenShape -> WearChoicePage(
            stringResource(WearR.string.wear_screen_shape),
            WearPreference.Shape.options.map { it to screenShapeLabel(it) },
            preferences.shape,
            onBack,
            icon = { selectionIcon(selection, it) },
        ) { preferenceViewModel.set(WearPreference.Shape, it) }

        WearSelection.LinkMode -> WearChoicePage(
            stringResource(WearR.string.wear_link_mode),
            WearPreference.Link.options.map { it to linkModeLabel(it) },
            preferences.link,
            onBack,
            icon = { selectionIcon(selection, it) },
        ) { preferenceViewModel.set(WearPreference.Link, it) }

        WearSelection.Language -> {
            val context = LocalContext.current
            // Observe configuration changes, but read system preferences independently of the app locale.
            LocalConfiguration.current
            val system = LocaleManagerCompat.getSystemLocales(context)
            WearLanguagePage(state.currentAppLocale, (0 until system.size()).mapNotNull { system[it] }, onBack) { tag ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val localeManager = context.getSystemService(Context.LOCALE_SERVICE) as? LocaleManager
                    if (localeManager != null) {
                        localeManager.applicationLocales =
                            if (tag == "system") {
                                LocaleList.getEmptyLocaleList()
                            } else {
                                LocaleList.forLanguageTags(tag.replace('_', '-'))
                            }
                        onAction(SettingsUiAction.SetLanguage(tag))
                        return@WearLanguagePage
                    }
                }
                onAction(SettingsUiAction.SetLanguage(tag))
                onAction(SettingsUiAction.RestartActivity)
            }
        }

        WearSelection.SuCompat -> WearChoicePage(
            stringResource(R.string.settings_sucompat),
            (0..2).map { it.toString() to suCompatModeLabel(it) },
            state.suCompatMode.toString(),
            onBack,
            enabled = state.suStatus == "supported",
            icon = { selectionIcon(selection, it) },
        ) { onAction(SettingsUiAction.SetSuCompatMode(it.toInt())) }
    }
}

/** Prefer exact regions, then supported locales with the same language and script. */
internal fun recommendedWearLanguages(system: List<Locale>): List<Locale> = system.mapNotNull { preferred ->
    supportedAppLocales.firstOrNull { it == preferred }
        ?: supportedAppLocales.firstOrNull { it.language == preferred.language && it.country == preferred.country && LocaleListCompat.matchesLanguageAndScript(it, preferred) }
        ?: supportedAppLocales.firstOrNull { it.country.isEmpty() && LocaleListCompat.matchesLanguageAndScript(it, preferred) }
        ?: supportedAppLocales.firstOrNull { LocaleListCompat.matchesLanguageAndScript(it, preferred) }
}.distinct()

@Composable
internal fun WearLanguagePage(selected: Locale?, system: List<Locale>, onBack: () -> Unit, onChoose: (String) -> Unit) {
    val recommended = recommendedWearLanguages(system)
    fun Locale.choice() = settingTag() to getDisplayName(this)
    val groups = listOf(
        stringResource(WearR.string.wear_recommended_languages) to (listOf("system" to stringResource(R.string.language_system_default)) + recommended.map { it.choice() }),
        stringResource(WearR.string.wear_other_languages) to (supportedAppLocales - recommended.toSet()).map { it.choice() }.sortedBy { it.second },
    )
    val selectedTag = selected?.let { recommendedWearLanguages(listOf(it)).firstOrNull() ?: it }?.settingTag() ?: "system"
    WearList(onBack = onBack) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.settings_language)) }
        groups.forEach { (heading, choices) ->
            if (choices.isNotEmpty()) {
                item { WearSectionHeader(spec, heading) }
                LazySegmentedColumn(choices, { it.first }) { (value, label) ->
                    RadioButton(
                        selected = value == selectedTag,
                        onSelect = { onChoose(value) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
                        label = { WearAutoMarqueeText(label) },
                    )
                }
            }
        }
    }
}

internal fun selectionIcon(selection: WearSelection, value: String): ImageVector = when (selection) {
    WearSelection.TimeDisplay -> Icons.Rounded.Schedule

    WearSelection.ToastDisplay -> Icons.Rounded.ChatBubble

    WearSelection.ScreenShape -> when (value) {
        "round" -> Icons.Rounded.Circle
        "square" -> Icons.Rounded.Square
        else -> Icons.Rounded.AutoAwesome
    }

    WearSelection.Language -> Icons.Rounded.Translate

    WearSelection.SuCompat -> Icons.Rounded.RemoveModerator

    WearSelection.LinkMode -> when (value) {
        "webview" -> Icons.Rounded.Watch
        "phone" -> Icons.Rounded.Smartphone
        else -> Icons.Rounded.AutoAwesome
    }

    WearSelection.PickerMode -> if (value == "auto") Icons.Rounded.AutoAwesome else Icons.Rounded.FolderOpen

    WearSelection.Palette, WearSelection.ColorSpec -> Icons.Rounded.AutoAwesome
}

@Composable
internal fun timeDisplayLabel(mode: String) = stringResource(
    when (mode) {
        "title" -> WearR.string.wear_time_mode_title
        "hidden" -> WearR.string.wear_time_mode_hidden
        else -> WearR.string.wear_time_mode_time
    },
)

/** The language tag stored in app_locale, shared with the phone. */
private fun Locale.settingTag() = if (country.isEmpty()) language else "${language}_$country"

@Composable
internal fun pickerModeLabel(mode: String) = stringResource(
    when (mode) {
        "builtin" -> WearR.string.wear_builtin_picker
        "system" -> WearR.string.wear_system_picker
        else -> WearR.string.wear_auto
    },
)

@Composable
internal fun screenShapeLabel(shape: String) = stringResource(
    when (shape) {
        "round" -> WearR.string.wear_shape_round
        "square" -> WearR.string.wear_shape_square
        else -> WearR.string.wear_auto
    },
)

@Composable
internal fun linkModeLabel(mode: String) = stringResource(
    when (mode) {
        "webview" -> WearR.string.wear_watch_webui
        "phone" -> WearR.string.wear_phone
        else -> WearR.string.wear_auto
    },
)

@Composable
internal fun suCompatModeLabel(mode: Int) = stringResource(
    when (mode) {
        1 -> R.string.settings_mode_disable_until_reboot
        2 -> R.string.settings_mode_disable_always
        else -> R.string.settings_mode_default
    },
)

@Composable
internal fun paletteLabel(style: PaletteStyle) = stringResource(
    when (style) {
        PaletteStyle.TonalSpot -> WearR.string.wear_palette_tonal_spot
        PaletteStyle.Neutral -> WearR.string.wear_palette_neutral
        PaletteStyle.Vibrant -> WearR.string.wear_palette_vibrant
        PaletteStyle.Expressive -> WearR.string.wear_palette_expressive
        PaletteStyle.Rainbow -> WearR.string.wear_palette_rainbow
        PaletteStyle.FruitSalad -> WearR.string.wear_palette_fruit_salad
        PaletteStyle.Monochrome -> WearR.string.wear_palette_monochrome
        PaletteStyle.Fidelity -> WearR.string.wear_palette_fidelity
        PaletteStyle.Content -> WearR.string.wear_palette_content
    },
)

@Composable
internal fun colorSpecLabel(spec: ColorSpec.SpecVersion) = stringResource(
    when (spec) {
        ColorSpec.SpecVersion.SPEC_2021 -> WearR.string.wear_color_spec_2021
        ColorSpec.SpecVersion.SPEC_2025 -> WearR.string.wear_color_spec_2025
    },
)

@Composable
internal fun WearToastSelectionPage(selected: String, onBack: () -> Unit, onChoose: (String) -> Unit) {
    val round = LocalConfiguration.current.isScreenRound
    val warning = rememberWearConfirmDialog(
        stringResource(WearR.string.wear_toast_curved),
        stringResource(WearR.string.wear_toast_square_warning),
    ) { onChoose("round") }
    WearChoicePage(
        stringResource(WearR.string.wear_toast_display),
        listOf("standard", "round").map { it to toastDisplayLabel(it) },
        selected,
        onBack,
    ) {
        if (it == "round" && !round) warning.show() else onChoose(it)
    }
}

@Composable
internal fun toastDisplayLabel(style: String) = stringResource(if (style == "round") WearR.string.wear_toast_curved else WearR.string.wear_toast_standard)
