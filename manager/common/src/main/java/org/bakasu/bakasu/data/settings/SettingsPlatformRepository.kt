package org.bakasu.bakasu.data.settings

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import com.topjohnwu.superuser.ShellUtils
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.Natives
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.data.shell.KsuCliRepository
import org.bakasu.bakasu.data.theme.ThemeRepository
import org.bakasu.bakasu.domain.model.AppearanceSetting
import org.bakasu.bakasu.domain.model.PlatformFeatureStatus
import org.bakasu.bakasu.domain.model.PlatformSetting
import org.bakasu.bakasu.domain.model.SettingsPlatformSnapshot
import org.bakasu.bakasu.magica.BootCompletedReceiver
import org.bakasu.bakasu.ui.theme.SharedThemeConfig

interface CardAppearanceSettings {
    fun load(snapshot: SettingsPlatformSnapshot): SettingsPlatformSnapshot
    fun setThemeMode(dark: Boolean?)
    suspend fun update(setting: AppearanceSetting.Card)
}

class SettingsPlatformRepository(
    private val application: Application,
    private val settings: AppSettingsRepository,
    private val themeConfig: SharedThemeConfig,
    private val themeRepository: ThemeRepository,
    private val cards: CardAppearanceSettings?,
    private val animationScale: AnimationScaleRepository,
    private val localeHelper: LocaleHelper,
    private val ksuCliRepository: KsuCliRepository,
) {
    private companion object {
        private val secureRandom = SecureRandom()
    }

    fun load(): SettingsPlatformSnapshot {
        val platform = settings.platform.value
        val app = settings.app.value
        themeConfig.forceDarkMode = themeRepository.loadThemeMode()
        themeConfig.seedColor = themeRepository.loadSeedColor()
        themeConfig.useDynamicColor = themeRepository.loadDynamicColorState()
        themeConfig.dynamicColorSpec = themeRepository.loadDynamicColorSpec()
        themeConfig.dynamicPaletteStyle = themeRepository.loadDynamicPaletteStyle(
            themeConfig.dynamicColorSpec,
        )
        themeConfig.useBuiltinMonoFont = platform.useBuiltinMonoFont
        themeConfig.isHighContrastMode = themeRepository.loadHighContrastMode()
        val systemDpi = application.resources.displayMetrics.densityDpi
        val currentDpi = platform.dpi ?: systemDpi
        val themeMode = when (themeConfig.forceDarkMode) {
            true -> 2
            false -> 1
            null -> 0
        }
        val snapshot = SettingsPlatformSnapshot(
            dpi = platform.dpi ?: 0,
            animationSpeed = animationScale.speed,
            predictiveBackAnimation = platform.predictiveBackAnimation,
            predictiveBackExitDirection = platform.predictiveBackExitDirection,
            themeMode = themeMode,
            useDynamicColor = themeConfig.useDynamicColor,
            dynamicColorSpec = themeConfig.dynamicColorSpec,
            dynamicPaletteStyle = themeConfig.dynamicPaletteStyle,
            currentLocaleTag = localeHelper.getCurrentAppLocale(application)?.toLanguageTag(),
            useAltIcon = platform.useAltIcon,
            systemDpi = systemDpi,
            currentDpi = currentDpi,
            checkManagerUpdate = app.checkManagerUpdate,
            checkBetaUpdate = app.checkBetaUpdate,
            checkModuleUpdate = loadModuleUpdatePreference(),
            proxy = settings.proxy,
            autoJailbreakEnabled = platform.autoJailbreak,
            useBuiltinMonoFont = themeConfig.useBuiltinMonoFont,
            useSoftReboot = platform.useSoftReboot,
            enableSwipeDismiss = platform.enableSwipeDismiss,
            pagerInterceptionMode = platform.pagerInterceptionMode.coerceIn(0, 2),
        )
        return cards?.load(snapshot) ?: snapshot
    }

    suspend fun updateAppearance(
        setting: AppearanceSetting,
    ): Result<SettingsPlatformSnapshot> = try {
        when (setting) {
            is AppearanceSetting.ThemeMode -> setThemeMode(setting.index)

            is AppearanceSetting.SeedColor -> {
                themeRepository.saveSeedColor(setting.color)
                themeConfig.seedColor = setting.color
            }

            is AppearanceSetting.DynamicColor -> {
                themeRepository.saveDynamicColorState(setting.enabled)
                themeConfig.useDynamicColor = setting.enabled
            }

            is AppearanceSetting.DynamicColorSpec -> {
                themeConfig.dynamicPaletteStyle = themeRepository.saveDynamicColorSpec(
                    setting.spec,
                    themeConfig.dynamicPaletteStyle,
                )
                themeConfig.dynamicColorSpec = setting.spec
            }

            is AppearanceSetting.DynamicPaletteStyle -> {
                themeConfig.dynamicPaletteStyle = themeRepository.saveDynamicPaletteStyle(
                    setting.style,
                    themeConfig.dynamicColorSpec,
                )
            }

            is AppearanceSetting.HighContrast -> {
                themeRepository.saveHighContrastMode(setting.enabled)
                themeConfig.isHighContrastMode = setting.enabled
            }

            is AppearanceSetting.Card -> checkNotNull(cards).update(setting)
        }
        Result.success(load())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    suspend fun updatePlatform(
        setting: PlatformSetting,
    ): Result<SettingsPlatformSnapshot> = try {
        when (setting) {
            PlatformSetting.InitializeFirstRun -> initializeFirstRun()

            is PlatformSetting.SetAnimationSpeed -> animationScale.speed = setting.speed

            is PlatformSetting.PredictiveBackAnimation ->
                settings.platform.update { it.copy(predictiveBackAnimation = setting.value) }

            is PlatformSetting.PredictiveBackExitDirection ->
                settings.platform.update { it.copy(predictiveBackExitDirection = setting.value) }

            is PlatformSetting.Dpi -> settings.platform.update { it.copy(dpi = setting.value) }

            is PlatformSetting.AlternateIcon -> {
                settings.platform.update { it.copy(useAltIcon = setting.enabled) }
                toggleLauncherIcon(setting.enabled)
            }

            is PlatformSetting.ManagerUpdateCheck -> {
                settings.app.update {
                    it.copy(checkManagerUpdate = setting.enabled, checkBetaUpdate = setting.enabled && it.checkBetaUpdate)
                }
            }

            is PlatformSetting.BetaUpdateCheck ->
                settings.app.update { it.copy(checkBetaUpdate = setting.enabled) }

            is PlatformSetting.SetProxy -> settings.saveProxy(setting.config)

            is PlatformSetting.ModuleUpdateCheck ->
                settings.app.update { it.copy(checkModuleUpdate = setting.enabled) }

            is PlatformSetting.Locale -> settings.platform.update { it.copy(locale = setting.tag) }

            is PlatformSetting.AutoJailbreak -> setAutoJailbreak(setting.enabled)

            is PlatformSetting.AdbRoot -> setAdbRoot(setting.enabled)

            is PlatformSetting.SuCompatMode -> settings.platform.update { it.copy(suCompatMode = setting.value) }

            is PlatformSetting.BuiltinMonospaceFont -> {
                settings.platform.update { it.copy(useBuiltinMonoFont = setting.enabled) }
                themeConfig.useBuiltinMonoFont = setting.enabled
            }

            is PlatformSetting.UseSoftReboot ->
                settings.platform.update { it.copy(useSoftReboot = setting.enabled) }

            is PlatformSetting.SwipeDismiss ->
                settings.platform.update { it.copy(enableSwipeDismiss = setting.enabled) }

            is PlatformSetting.PagerInterceptionMode ->
                settings.platform.update { it.copy(pagerInterceptionMode = setting.value.coerceIn(0, 2)) }
        }
        Result.success(load())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    fun isSoftRebootPreferred(): Boolean = Natives.isFullFeatured() &&
        (Natives.isLateLoadMode || settings.platform.value.useSoftReboot)

    suspend fun getFeatureStatus(): PlatformFeatureStatus = withContext(Dispatchers.IO) {
        PlatformFeatureStatus(
            suCompatPersistValue = runCatching {
                ksuCliRepository.getFeaturePersistValue("su_compat")
            }.getOrNull(),
            suStatus = runCatching {
                ksuCliRepository.getFeatureStatus("su_compat")
            }.getOrDefault(""),
            kernelUmountStatus = runCatching {
                ksuCliRepository.getFeatureStatus("kernel_umount")
            }.getOrDefault(""),
            adbRootStatus = runCatching {
                ksuCliRepository.getFeatureStatus("adb_root")
            }.getOrDefault(""),
            adbRootEnabled = runCatching {
                ksuCliRepository.getFeaturePersistValue("adb_root") == 1L
            }.getOrDefault(false),
            adbRootValue = runCatching {
                ksuCliRepository.getFeatureValue("adb_root")
            }.getOrNull(),
            shellSuAdbOnlyStatus = runCatching {
                ksuCliRepository.getFeatureStatus("shell_su_adb_only")
            }.getOrDefault(""),
            shellSuAdbOnlyPersistValue = runCatching {
                ksuCliRepository.getFeaturePersistValue("shell_su_adb_only")
            }.getOrNull(),
            shellSuAdbOnlyValue = runCatching {
                ksuCliRepository.getFeatureValue("shell_su_adb_only")
            }.getOrNull(),
            sulogStatus = runCatching {
                ksuCliRepository.getFeatureStatus("sulog")
            }.getOrDefault(""),
            sulogValue = runCatching {
                ksuCliRepository.getFeatureValue("sulog")
            }.getOrNull(),
            selinuxHideStatus = runCatching {
                ksuCliRepository.getFeatureStatus("selinux_hide")
            }.getOrDefault(""),
        )
    }

    private fun setThemeMode(index: Int) {
        val forceDark = when (index) {
            1 -> false
            2 -> true
            else -> null
        }
        themeRepository.saveThemeMode(forceDark)
        themeConfig.forceDarkMode = forceDark
        cards?.setThemeMode(forceDark)
    }

    private fun initializeFirstRun() {
        if (settings.platform.value.firstRun) {
            settings.platform.update { it.copy(firstRun = false) }
        }
    }

    private fun setAutoJailbreak(enabled: Boolean) {
        application.packageManager.setComponentEnabledSetting(
            ComponentName(application, BootCompletedReceiver::class.java),
            if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            },
            PackageManager.DONT_KILL_APP,
        )
        settings.platform.update { it.copy(autoJailbreak = enabled) }
    }

    private fun setAdbRoot(enabled: Boolean) {
        if (ksuCliRepository.execKsud("feature set adb_root ${if (enabled) 1 else 0}", true)) {
            ShellUtils.fastCmd("setprop ctl.restart adbd")
            ksuCliRepository.execKsud("feature save", true)
        }
    }

    private fun toggleLauncherIcon(useAlt: Boolean) {
        val packageName = application.packageName
        val main = ComponentName(packageName, "org.bakasu.bakasu.ui.MainActivity")
        val alias = ComponentName(packageName, "org.bakasu.bakasu.ui.MainActivityAlias")
        application.packageManager.setComponentEnabledSetting(
            if (useAlt) alias else main,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        application.packageManager.setComponentEnabledSetting(
            if (useAlt) main else alias,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    private fun loadModuleUpdatePreference(): Boolean {
        val current = settings.app.value
        current.checkModuleUpdate?.let { return it }
        settings.app.update { it.copy(checkModuleUpdate = it.checkModuleUpdate ?: it.checkManagerUpdate) }
        return current.checkManagerUpdate
    }

    val intentToken: String
        get() {
            val existing = settings.platform.value.intentToken
            if (!existing.isNullOrBlank()) return existing
            val token = ByteArray(32).also(secureRandom::nextBytes)
                .joinToString(separator = "") { "%02x".format(it) }
            settings.platform.update { it.copy(intentToken = token) }
            return token
        }
}
