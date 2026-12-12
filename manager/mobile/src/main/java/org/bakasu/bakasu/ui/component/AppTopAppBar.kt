package org.bakasu.bakasu.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.bakasu.bakasu.ui.component.liquid.lens
import org.bakasu.bakasu.ui.component.liquid.vibrancy
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.ThemeConfig
import org.bakasu.bakasu.ui.theme.blurEffect
import org.bakasu.bakasu.ui.theme.isInDarkTheme
import org.bakasu.bakasu.ui.util.LocalBlurState
import org.bakasu.bakasu.ui.util.LocalTopBarHeightState
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop

/** Breathing room inside a pill, and the gap each one keeps from its neighbour. */
private val PillHorizontalPadding = 6.dp

/** Strong enough to smear scrolling content into an unreadable wash behind a pill. */
private val PillBlurRadius = 16.dp

internal val isGlassTopAppBarActive: Boolean
    @Composable get() = koinInject<ThemeConfig>().isGlassTopAppBarEnabled && LocalBlurState.current != null

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun rememberCollapsedTopAppBarState(hasSubtitle: Boolean = false): TopAppBarState {
    val expandedHeight = if (hasSubtitle) {
        TopAppBarDefaults.LargeFlexibleAppBarWithSubtitleExpandedHeight
    } else {
        TopAppBarDefaults.LargeFlexibleAppBarWithoutSubtitleExpandedHeight
    }
    val collapsedOffset = with(LocalDensity.current) {
        (TopAppBarDefaults.LargeAppBarCollapsedHeight - expandedHeight).roundToPx().toFloat()
    }
    return rememberTopAppBarState(
        initialHeightOffsetLimit = collapsedOffset,
        initialHeightOffset = collapsedOffset,
    )
}

@Composable
fun TopBarIconPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val buttonModifier = if (isGlassTopAppBarActive) {
        modifier
            .padding(horizontal = PillHorizontalPadding)
            .glassTopBarSurface()
            .size(40.dp)
    } else {
        modifier
    }

    IconButton(onClick = onClick, modifier = buttonModifier, enabled = enabled, content = content)
}

@Composable
internal fun Modifier.glassTopBarSurface(): Modifier {
    val backdrop = LocalBlurState.current ?: return this
    val themeConfig = koinInject<ThemeConfig>()
    val isInDark = isInDarkTheme(themeConfig.forceDarkMode)
    val containerColor = MaterialTheme.colorScheme.surfaceBright.copy(alpha = koinInject<CardConfig>().cardAlpha)

    return dropShadow(
        shape = CircleShape,
        shadow = Shadow(
            radius = 4.dp,
            color = Color.Black,
            alpha = if (isInDark) 0.2f else 0.1f,
        ),
    ).drawBackdrop(
        backdrop = backdrop,
        shape = { CircleShape },
        effects = {
            vibrancy()
            blur(PillBlurRadius.toPx())
            lens(
                refractionHeight = 12.dp.toPx(),
                refractionAmount = 12.dp.toPx(),
            )
        },
        onDrawSurface = { drawRect(containerColor) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppTopAppBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
    subtitle: (@Composable () -> Unit)? = null,
    containerColor: Color = appTopAppBarContainerColor(),
    belowBar: (@Composable () -> Unit)? = null,
) {
    val windowInsets = TopAppBarDefaults.windowInsets
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
        .add(WindowInsets(left = 12.dp))
    val topBarHeightState = LocalTopBarHeightState.current
    val glass = isGlassTopAppBarActive
    val color = if (glass) Color.Transparent else containerColor
    val bar: @Composable () -> Unit = {
        LargeFlexibleTopAppBar(
            title = title,
            subtitle = subtitle,
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = windowInsets,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = color, scrolledContainerColor = color),
            scrollBehavior = scrollBehavior,
        )
    }
    val content: @Composable () -> Unit = {
        if (belowBar == null) {
            bar()
        } else {
            Column {
                bar()
                belowBar()
            }
        }
    }
    val reportHeightModifier = Modifier.onSizeChanged { size ->
        if (size.height > 0) {
            topBarHeightState?.intValue = size.height
        }
    }
    if (glass) {
        GlassTopAppBar(
            hasTabs = belowBar != null,
            modifier = reportHeightModifier,
            content = content,
        )
    } else {
        Box(reportHeightModifier.blurEffect()) { content() }
    }
}

@Composable
private fun GlassTopAppBar(
    hasTabs: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val radius = koinInject<ThemeConfig>().topBarBlurRadius
    val blurModifier = if (radius > 0) {
        Modifier
            .blurEffect(progressiveGradient = ProgressiveBlur.Top, blurRadiusDp = radius.toFloat())
            .padding(bottom = if (hasTabs) 5.dp else 0.dp)
    } else {
        Modifier
    }
    Box(modifier.then(blurModifier)) { content() }
}

@Composable
internal fun appTopAppBarContainerColor(): Color = if (koinInject<ThemeConfig>().isEnableBlur) {
    Color.Transparent
} else {
    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = koinInject<CardConfig>().cardAlpha)
}
