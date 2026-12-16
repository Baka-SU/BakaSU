package org.bakasu.bakasu.data.settings

import org.bakasu.bakasu.domain.model.AppPreferences
import org.bakasu.bakasu.domain.model.BackgroundPreferences
import org.bakasu.bakasu.domain.model.CardPreferences
import org.bakasu.bakasu.domain.model.ModulePreferences
import org.bakasu.bakasu.domain.model.SuperUserPreferences

internal fun LegacyPreferences.bridgeConfig() = CompanionBridgeConfig(
    address = this["wear_bridge_address"] as? String,
    name = this["wear_bridge_name"] as? String,
    secret = this["wear_bridge_secret"] as? String,
    enabled = this["wear_bridge_enabled"] as? Boolean,
    remembered = this["wear_bridge_remembered"] as? Boolean ?: false,
)

internal fun LegacyPreferences.appPreferences() = AppPreferences(
    checkManagerUpdate = this["check_update"] as? Boolean ?: true,
    checkBetaUpdate = this["check_beta_update"] as? Boolean ?: true,
    checkModuleUpdate = this["check_module_update"] as? Boolean,
    simpleMode = this["is_simple_mode"] as? Boolean ?: false,
    showNavigationBarBadge = this["show_navigation_bar_badge"] as? Boolean ?: true,
    showHomeCardIcons = this["show_home_card_icons"] as? Boolean ?: false,
    sortStarsFirst = this["module_repo_sort_star_first"] as? Boolean ?: false,
    autoExitAfterFlash = this["auto_exit_after_flash"] as? Boolean ?: false,
    sulogFilters = (this["sulog_filters"] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
    superUser = SuperUserPreferences(
        showSystemApps = this["show_system_apps"] as? Boolean ?: false,
        sortType = this["current_sort_type"] as? String ?: "NAME",
        reverseOrder = this["reverse_order"] as? Boolean ?: false,
    ),
)

internal fun LegacyPreferences.modulePreferences() = ModulePreferences(
    sortEnabledFirst = this["module_sort_enabled_first"] as? Boolean ?: false,
    sortActionFirst = this["module_sort_action_first"] as? Boolean ?: false,
    showMoreModuleInfo = this["show_more_module_info"] as? Boolean ?: false,
)

internal fun LegacyPreferences.platformPreferences() = PlatformPreferences(
    locale = this["app_locale"] as? String ?: "system",
    dpi = this["app_dpi"] as? Int,
    predictiveBackAnimation = this["predictive_back_animation"] as? String ?: "",
    predictiveBackExitDirection = this["predictive_back_exit_direction"] as? String ?: "",
    useAltIcon = this["use_alt_icon"] as? Boolean ?: false,
    useBuiltinMonoFont = this["use_builtin_monospace_font"] as? Boolean ?: false,
    autoJailbreak = this["auto_jailbreak"] as? Boolean ?: false,
    useSoftReboot = this["use_soft_reboot"] as? Boolean ?: false,
    enableSwipeDismiss = this["enable_swipe_dismiss"] as? Boolean ?: true,
    pagerInterceptionMode = this["pager_interception_mode"] as? Int ?: 1,
    suCompatMode = this["su_compat_mode"] as? Int,
    firstRun = this["is_first_run"] as? Boolean ?: true,
    webDebugging = this["enable_web_debugging"] as? Boolean ?: false,
    intentToken = this["intent_token"] as? String,
)

internal fun LegacyPreferences.themePreferences() = ThemePreferences(
    highContrast = this["high_contrast_mode"] as? Boolean ?: false,
    mode = this["theme_mode"] as? String ?: "system",
    seedColor = this["theme_seed_color"] as? Int,
    legacyColor = this["theme_colors"] as? String,
    dynamicColor = this["use_dynamic_color"] as? Boolean ?: true,
    colorSpec = this["dynamic_color_spec"] as? String,
    paletteStyle = this["dynamic_palette_style"] as? String,
)

internal fun LegacyPreferences.backgroundPreferences() = BackgroundPreferences(
    uri = this["custom_background"] as? String,
    dim = (this["background_dim"] as? Float)?.takeIf { it.isFinite() } ?: 0f,
    blur = this["enable_blur"] as? Boolean ?: false,
    glassTopBar = this["enable_new_top_bar"] as? Boolean ?: false,
    topBarBlurRadius = this["top_bar_blur_radius"] as? Int,
    experimentalBlur = this["enable_blur_exp"] as? Boolean ?: false,
    bottomBarStyle = this["bottom_bar_style"] as? Int ?: 0,
    useSeedColor = this["use_background_seed_color"] as? Boolean ?: false,
    cachedSeedColor = this["cached_seed_color"] as? Int,
)

internal fun LegacyPreferences.cardPreferences() = CardPreferences(
    alpha = (this["card_alpha"] as? Float)?.takeIf { it.isFinite() } ?: 1f,
    customBackground = this["custom_background_enabled"] as? Boolean ?: false,
    flashBackground = this["flash_card_background_enabled"] as? Boolean ?: true,
    shadow = this["is_shadow_enabled"] as? Boolean ?: true,
    customAlpha = this["is_custom_alpha_set"] as? Boolean ?: false,
    darkMode = this["is_user_dark_mode_enabled"] as? Boolean ?: false,
    lightMode = this["is_user_light_mode_enabled"] as? Boolean ?: false,
)
