package org.bakasu.bakasu.ui.component

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailColors
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bakasu.bakasu.ui.screen.BottomBarDestination
import org.bakasu.bakasu.ui.theme.BottomBarStyle
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.ThemeConfig
import org.bakasu.bakasu.ui.theme.blurEffect
import org.bakasu.bakasu.ui.util.LocalHandlePageChange
import org.bakasu.bakasu.ui.util.LocalNavigationRailPresentState
import org.bakasu.bakasu.ui.util.LocalPagerState
import org.bakasu.bakasu.ui.util.LocalSelectedPage
import org.bakasu.bakasu.ui.viewmodel.HomeViewModel
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import top.yukonga.miuix.kmp.blur.ProgressiveBlur

@SuppressLint("ContextCastToActivity")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NavigationBar(
    modifier: Modifier = Modifier,
    destinations: List<BottomBarDestination>,
    isBottomBar: Boolean,
) {
    val themeConfig: ThemeConfig = koinInject()
    val cardConfig: CardConfig = koinInject()
    val homeViewModel = koinViewModel<HomeViewModel>()
    val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val superuserCount = uiState.systemInfo.superuserCount
    val moduleCount = uiState.systemInfo.moduleCount
    val showNavigationBarBadge = uiState.showNavigationBarBadge
    val page = LocalSelectedPage.current
    val handlePageChange = LocalHandlePageChange.current

    if (isBottomBar && themeConfig.bottomBarStyle == BottomBarStyle.FLOATING) {
        FloatingNavigationBar(
            items = destinations,
            selectedIndex = page,
            pagerState = LocalPagerState.current,
            onPageSelected = handlePageChange,
            blurEnabled = themeConfig.isEnableBlur,
            liquidGlass = themeConfig.liquidGlassBottomBar,
            modifier = modifier,
        ) { destination ->
            DestinationBadge(
                dest = destination,
                superUser = superuserCount,
                module = moduleCount,
                show = showNavigationBarBadge,
            )
        }
    } else if (isBottomBar) {
        val glass = isGlassTopAppBarActive
        val blurRadius = themeConfig.topBarBlurRadius
        val bottomBarBlurModifier = if (glass) {
            if (blurRadius > 0) {
                Modifier.blurEffect(
                    compensateHorizontalOverscroll = false,
                    compensateVerticalOverscroll = false,
                    useFixedSurfaceBoundsForOverscroll = false,
                    progressiveGradient = ProgressiveBlur.Bottom,
                    blurRadiusDp = blurRadius.toFloat(),
                )
            } else {
                Modifier
            }
        } else {
            Modifier.blurEffect(
                compensateHorizontalOverscroll = false,
                compensateVerticalOverscroll = false,
                useFixedSurfaceBoundsForOverscroll = false,
            )
        }
        FlexibleBottomAppBar(
            modifier = modifier
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                )
                .then(bottomBarBlurModifier),
            containerColor =
                if (themeConfig.isEnableBlur || glass) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.surfaceContainer.copy(cardConfig.cardAlpha)
                },
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            destinations.forEachIndexed { index, destination ->
                BottomBarNavigationItem(
                    isSelected = index == page,
                    destination = destination,
                    onClick = {
                        handlePageChange(index)
                    },
                    superuserCount = superuserCount,
                    moduleCount = moduleCount,
                    showNavigationBarBadge = showNavigationBarBadge,
                )
            }
        }
    } else {
        val navigationRailPresentState = LocalNavigationRailPresentState.current
        DisposableEffect(navigationRailPresentState) {
            navigationRailPresentState?.value = true
            onDispose {
                navigationRailPresentState?.value = false
            }
        }
        Box(
            modifier = modifier
                .then(
                    if (themeConfig.isEnableBlur) {
                        Modifier.blurEffect(
                            compensateHorizontalOverscroll = false,
                            compensateVerticalOverscroll = false,
                            useFixedSurfaceBoundsForOverscroll = false,
                        )
                    } else {
                        Modifier.background(
                            MaterialTheme.colorScheme.surfaceContainer.copy(cardConfig.cardAlpha),
                        )
                    },
                )
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Start),
                ),
        ) {
            WideNavigationRail(
                colors = WideNavigationRailColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modalContainerColor = WideNavigationRailDefaults.colors().modalContainerColor,
                    modalScrimColor = WideNavigationRailDefaults.colors().modalScrimColor,
                    modalContentColor = WideNavigationRailDefaults.colors().modalContentColor,
                ),
            ) {
                destinations.forEachIndexed { index, destination ->
                    NavigationRailItem(
                        isSelected = index == page,
                        destination = destination,
                        onClick = {
                            handlePageChange(index)
                        },
                        superuserCount = superuserCount,
                        moduleCount = moduleCount,
                        showNavigationBarBadge = showNavigationBarBadge,
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationRailItem(
    isSelected: Boolean,
    destination: BottomBarDestination,
    onClick: () -> Unit,
    superuserCount: Int,
    moduleCount: Int,
    showNavigationBarBadge: Boolean,
) {
    WideNavigationRailItem(
        railExpanded = false,
        selected = isSelected,
        onClick = onClick,
        icon = {
            BadgedBox(
                badge = {
                    DestinationBadge(
                        dest = destination,
                        superUser = superuserCount,
                        module = moduleCount,
                        show = showNavigationBarBadge,
                    )
                },
            ) {
                if (isSelected) {
                    Icon(destination.iconSelected, stringResource(destination.label))
                } else {
                    Icon(destination.iconNotSelected, stringResource(destination.label))
                }
            }
        },
        label = {
            Text(
                stringResource(destination.label),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        },
    )
}

@Composable
private fun RowScope.BottomBarNavigationItem(
    isSelected: Boolean,
    destination: BottomBarDestination,
    onClick: () -> Unit,
    superuserCount: Int,
    moduleCount: Int,
    showNavigationBarBadge: Boolean,
) {
    NavigationBarItem(
        selected = isSelected,
        onClick = onClick,
        icon = {
            BadgedBox(
                badge = {
                    DestinationBadge(
                        dest = destination,
                        superUser = superuserCount,
                        module = moduleCount,
                        show = showNavigationBarBadge,
                    )
                },
            ) {
                if (isSelected) {
                    Icon(destination.iconSelected, stringResource(destination.label))
                } else {
                    Icon(destination.iconNotSelected, stringResource(destination.label))
                }
            }
        },
        label = {
            Text(
                stringResource(destination.label),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        },
        alwaysShowLabel = false,
    )
}

@Composable
private fun DestinationBadge(
    dest: BottomBarDestination,
    superUser: Int,
    module: Int,
    show: Boolean,
) {
    val count = when (dest) {
        BottomBarDestination.SuperUser -> superUser
        BottomBarDestination.Module -> module
        else -> 0
    }

    AnimatedVisibility(
        visible = count > 0 && show,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Badge(
            containerColor = MaterialTheme.colorScheme.primary,
        ) {
            Text(count.toString())
        }
    }
}
