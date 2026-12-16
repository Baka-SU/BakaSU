package org.bakasu.bakasu.domain.model

import androidx.annotation.StringRes
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2021
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2025
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2026
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeCmf
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import java.util.Locale
import org.bakasu.bakasu.R

val supportedAppLocales = listOf(
    "en", "ar", "az", "be", "bn", "bn-BD", "bs", "da", "de", "es", "et", "fa", "fil", "fr", "gl", "hi", "hr", "hu",
    "id", "it", "he", "ja", "kn", "ko", "lt", "lv", "mr", "ms", "nl", "pl", "pt", "pt-BR", "ro", "ru", "sl", "sr",
    "te", "th", "tk", "tr", "uk", "vi", "zh-CN", "zh-HK", "zh-TW",
).map(Locale::forLanguageTag)

enum class PaletteStyle(
    @param:StringRes val label: Int,
    val createScheme: (Hct, Boolean, Double, ColorSpec.SpecVersion, DynamicScheme.Platform) -> DynamicScheme,
    val specs: Set<ColorSpec.SpecVersion> = setOf(SPEC_2021),
) {
    TonalSpot(R.string.palette_tonal_spot, ::SchemeTonalSpot, setOf(SPEC_2021, SPEC_2025)),
    Neutral(R.string.palette_neutral, ::SchemeNeutral, setOf(SPEC_2021, SPEC_2025)),
    Vibrant(R.string.palette_vibrant, ::SchemeVibrant, setOf(SPEC_2021, SPEC_2025)),
    Expressive(R.string.palette_expressive, ::SchemeExpressive, setOf(SPEC_2021, SPEC_2025)),
    Rainbow(R.string.palette_rainbow, ::SchemeRainbow),
    FruitSalad(R.string.palette_fruit_salad, ::SchemeFruitSalad),
    Monochrome(R.string.palette_monochrome, ::SchemeMonochrome),
    Fidelity(R.string.palette_fidelity, ::SchemeFidelity),
    Content(R.string.palette_content, ::SchemeContent),
    Cmf(R.string.palette_cmf, ::SchemeCmf, setOf(SPEC_2026)),
}

val supportedColorSpecs = ColorSpec.SpecVersion.entries.filter { spec -> PaletteStyle.entries.any { spec in it.specs } }

fun ColorSpec.SpecVersion.availablePaletteStyles(): List<PaletteStyle> = PaletteStyle.entries.filter { this in it.specs }

fun PaletteStyle.coerceCompatibleWith(spec: ColorSpec.SpecVersion): PaletteStyle = if (spec in specs) this else spec.availablePaletteStyles().first()

enum class AnimationSpeed(
    val multiplier: Float,
    @param:StringRes val label: Int,
    @param:StringRes val shortLabel: Int = label,
) {
    Off(0f, R.string.animation_speed_off),
    Half(0.5f, R.string.animation_speed_half),
    ThreeQuarters(0.75f, R.string.animation_speed_three_quarters),
    Normal(1f, R.string.animation_speed_normal, R.string.animation_speed_normal_short),
    OneAndQuarter(1.25f, R.string.animation_speed_one_and_quarter),
    OneAndHalf(1.5f, R.string.animation_speed_one_and_half),
    Double(2f, R.string.animation_speed_double),
    ;

    companion object {
        val range = Off.multiplier..Double.multiplier
    }
}

data class SettingsPlatformSnapshot(
    val animationSpeed: Float = AnimationSpeed.Normal.multiplier,
    val dpi: Int = 0,
    val predictiveBackAnimation: String = "",
    val predictiveBackExitDirection: String = "",
    val themeMode: Int = 0,
    val useDynamicColor: Boolean = false,
    val dynamicColorSpec: ColorSpec.SpecVersion = SPEC_2021,
    val dynamicPaletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val currentLocaleTag: String? = null,
    val useAltIcon: Boolean = false,
    val cardAlpha: Float = 1f,
    val backgroundDim: Float = 0f,
    val customBackgroundEnabled: Boolean = false,
    val flashCardBackgroundEnabled: Boolean = true,
    val systemDpi: Int = 0,
    val currentDpi: Int = 0,
    val checkManagerUpdate: Boolean = true,
    val checkBetaUpdate: Boolean = true,
    val checkModuleUpdate: Boolean = true,
    val proxy: ProxyConfig = ProxyConfig(),
    val autoJailbreakEnabled: Boolean = false,
    val useBuiltinMonoFont: Boolean = false,
    val useSoftReboot: Boolean = false,
    val enableSwipeDismiss: Boolean = true,
    val pagerInterceptionMode: Int = 1,
)

data class PlatformFeatureStatus(
    val suCompatPersistValue: Long? = null,
    val suStatus: String = "",
    val kernelUmountStatus: String = "",
    val adbRootStatus: String = "",
    val adbRootEnabled: Boolean = false,
    val adbRootValue: Long? = null,
    val shellSuAdbOnlyStatus: String = "",
    val shellSuAdbOnlyPersistValue: Long? = null,
    val shellSuAdbOnlyValue: Long? = null,
    val sulogStatus: String = "",
    val sulogValue: Long? = null,
    val selinuxHideStatus: String = "",
)

sealed interface AppearanceSetting {
    data class ThemeMode(val index: Int) : AppearanceSetting
    data class SeedColor(val color: Int) : AppearanceSetting
    data class DynamicColor(val enabled: Boolean) : AppearanceSetting
    data class DynamicColorSpec(val spec: ColorSpec.SpecVersion) : AppearanceSetting
    data class DynamicPaletteStyle(val style: PaletteStyle) : AppearanceSetting
    data class HighContrast(val enabled: Boolean) : AppearanceSetting

    sealed interface Card : AppearanceSetting
    data class CustomBackground(val uri: String) : Card
    data object RemoveCustomBackground : Card
    data class CardAlpha(val value: Float) : Card
    data class BackgroundDim(val value: Float) : Card
    data class FlashCardBackground(val enabled: Boolean) : Card
    data object SaveCardConfig : Card
}

sealed interface PlatformSetting {
    data object InitializeFirstRun : PlatformSetting
    data class SetAnimationSpeed(val speed: Float) : PlatformSetting
    data class PredictiveBackAnimation(val value: String) : PlatformSetting
    data class PredictiveBackExitDirection(val value: String) : PlatformSetting
    data class Dpi(val value: Int) : PlatformSetting
    data class AlternateIcon(val enabled: Boolean) : PlatformSetting
    data class ManagerUpdateCheck(val enabled: Boolean) : PlatformSetting
    data class BetaUpdateCheck(val enabled: Boolean) : PlatformSetting
    data class SetProxy(val config: ProxyConfig) : PlatformSetting
    data class ModuleUpdateCheck(val enabled: Boolean) : PlatformSetting
    data class Locale(val tag: String) : PlatformSetting
    data class AutoJailbreak(val enabled: Boolean) : PlatformSetting
    data class AdbRoot(val enabled: Boolean) : PlatformSetting
    data class SuCompatMode(val value: Int) : PlatformSetting
    data class BuiltinMonospaceFont(val enabled: Boolean) : PlatformSetting
    data class UseSoftReboot(val enabled: Boolean) : PlatformSetting
    data class SwipeDismiss(val enabled: Boolean) : PlatformSetting
    data class PagerInterceptionMode(val value: Int) : PlatformSetting
}
