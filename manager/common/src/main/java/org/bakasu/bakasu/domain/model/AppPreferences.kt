package org.bakasu.bakasu.domain.model

import kotlinx.serialization.Serializable

/** Manager options shared by the home, settings and module screens. */
@Serializable
data class AppPreferences(
    val checkManagerUpdate: Boolean = true,
    val checkBetaUpdate: Boolean = true,
    val checkModuleUpdate: Boolean? = null,
    val simpleMode: Boolean = false,
    val showNavigationBarBadge: Boolean = true,
    val showHomeCardIcons: Boolean = false,
    val sortStarsFirst: Boolean = false,
    val autoExitAfterFlash: Boolean = false,
    val sulogFilters: Set<String> = emptySet(),
    val superUser: SuperUserPreferences = SuperUserPreferences(),
)

@Serializable
data class SuperUserPreferences(
    val showSystemApps: Boolean = false,
    val sortType: String = "NAME",
    val reverseOrder: Boolean = false,
)

@Serializable
data class CardPreferences(
    val alpha: Float = 1f,
    val customBackground: Boolean = false,
    val flashBackground: Boolean = true,
    val shadow: Boolean = true,
    val customAlpha: Boolean = false,
    val darkMode: Boolean = false,
    val lightMode: Boolean = false,
)

@Serializable
data class BackgroundPreferences(
    val uri: String? = null,
    val dim: Float = 0f,
    val blur: Boolean = false,
    val glassTopBar: Boolean = false,
    val topBarBlurRadius: Int? = null,
    val experimentalBlur: Boolean = false,
    val bottomBarStyle: Int = 0,
    val liquidGlassBottomBar: Boolean = false,
    val useSeedColor: Boolean = false,
    val cachedSeedColor: Int? = null,
)
