package org.bakasu.bakasu.data.settings

import android.app.Application
import android.content.res.Configuration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.domain.model.AppearanceSetting
import org.bakasu.bakasu.domain.model.SettingsPlatformSnapshot
import org.bakasu.bakasu.ui.theme.BackgroundManager
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.ThemeConfig

class MobileCardAppearanceSettings(
    private val application: Application,
    private val settings: AppSettingsRepository,
    private val themeConfig: ThemeConfig,
    private val backgroundManager: BackgroundManager,
    private val cardConfig: CardConfig,
) : CardAppearanceSettings {
    override fun load(snapshot: SettingsPlatformSnapshot): SettingsPlatformSnapshot {
        backgroundManager.loadCustomBackground()
        val customBackground = themeConfig.customBackgroundUri != null
        cardConfig.load()
        cardConfig.updateBackground(customBackground)
        val dark = themeConfig.forceDarkMode
        cardConfig.updateThemePreference(darkMode = dark, lightMode = dark?.not())
        if (dark == null && isSystemDark()) cardConfig.setThemeDefaults(true)
        cardConfig.save()
        return snapshot.copy(
            cardAlpha = cardConfig.cardAlpha,
            backgroundDim = themeConfig.backgroundDim,
            customBackgroundEnabled = customBackground,
            flashCardBackgroundEnabled = cardConfig.isFlashCardBackgroundEnabled,
        )
    }

    override fun setThemeMode(dark: Boolean?) {
        cardConfig.updateThemePreference(darkMode = dark, lightMode = dark?.not())
        cardConfig.setThemeDefaults(dark ?: isSystemDark())
        cardConfig.save()
    }

    override suspend fun update(setting: AppearanceSetting.Card) {
        when (setting) {
            is AppearanceSetting.CustomBackground -> {
                check(
                    backgroundManager.saveAndApplyCustomBackground(
                        application,
                        setting.uri.toUri(),
                    ),
                )
                backgroundManager.saveBackgroundDim(0.3f)
                backgroundManager.saveEnableBlur(true)
                backgroundManager.saveEnableBlurExp(false)
                backgroundManager.saveUseBackgroundSeedColor(true)
                backgroundManager.saveEnableHighContrastMode(false)
                cardConfig.cardElevation = 0.dp
                cardConfig.updateBackground(true)
                cardConfig.save()
            }

            AppearanceSetting.RemoveCustomBackground -> removeCustomBackground()

            is AppearanceSetting.CardAlpha -> {
                cardConfig.cardAlpha = setting.value
                cardConfig.isCustomAlphaSet = true
                settings.putBoolean("is_custom_alpha_set", true)
                settings.putFloat("card_alpha", setting.value)
            }

            is AppearanceSetting.BackgroundDim ->
                backgroundManager.saveBackgroundDim(setting.value)

            is AppearanceSetting.FlashCardBackground -> {
                cardConfig.isFlashCardBackgroundEnabled = setting.enabled
                // Persist only this flag: CardConfig.save() rewrites cardAlpha with the resolved
                // value and would clobber a stored custom alpha.
                settings.putBoolean("flash_card_background_enabled", setting.enabled)
            }

            AppearanceSetting.SaveCardConfig -> cardConfig.save()
        }
    }

    private fun removeCustomBackground() {
        backgroundManager.clearCustomBackground(application)
        cardConfig.cardAlpha = 1f
        cardConfig.isCustomAlphaSet = false
        cardConfig.isCustomBackgroundEnabled = false
        cardConfig.save()
        backgroundManager.saveBackgroundDim(0f)
        backgroundManager.saveEnableBlurExp(false)
        backgroundManager.saveUseBackgroundSeedColor(false)
        backgroundManager.saveEnableHighContrastMode(false)
    }

    private fun isSystemDark(): Boolean = application.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
}
