// Copyright 2025, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package org.bakasu.bakasu.ui.component

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import org.bakasu.bakasu.ui.component.liquid.lens
import org.bakasu.bakasu.ui.component.liquid.vibrancy
import org.bakasu.bakasu.ui.screen.BottomBarDestination
import org.bakasu.bakasu.ui.theme.blurEffect
import org.bakasu.bakasu.ui.util.LocalBlurState
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop

private val FloatingBarShape = RoundedCornerShape(50.dp)
private val FloatingBarShadow = Shadow(radius = 10.dp, color = Color.Black, alpha = 0.2f)
private val BarHorizontalPadding = 4.dp
private val BarVerticalPadding = 4.dp
private val ItemWidth = 76.dp
private val ItemHeight = 56.dp
private val IndicatorHorizontalInset = 2.dp
private val IndicatorBlurRadius = 12.dp
private val IconSize = 24.dp

@Composable
internal fun FloatingNavigationBar(
    items: List<BottomBarDestination>,
    selectedIndex: Int,
    pagerState: PagerState,
    onPageSelected: (Int) -> Unit,
    blurEnabled: Boolean,
    modifier: Modifier = Modifier,
    badge: @Composable (BottomBarDestination) -> Unit,
) {
    if (items.isEmpty()) return

    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val captionBarBottom = WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
    val animatedCaptionBarHeight by animateDpAsState(
        targetValue = captionBarBottom,
        animationSpec = tween(durationMillis = 300),
        label = "floatingNavigationCaptionBarHeight",
    )
    val barWidth = BarHorizontalPadding * 2 + ItemWidth * items.size
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val indicatorColor = MaterialTheme.colorScheme.secondaryContainer
    val selectPage by rememberUpdatedState(onPageSelected)
    var dragPosition by remember(items, pagerState) { mutableStateOf<Float?>(null) }
    var dragTarget by remember(items, pagerState) { mutableStateOf<Int?>(null) }

    LaunchedEffect(items, pagerState, dragTarget) {
        val target = dragTarget ?: return@LaunchedEffect
        val start = dragPosition ?: return@LaunchedEffect
        animate(initialValue = start, targetValue = target.toFloat()) { value, _ ->
            if (dragTarget == target) dragPosition = value
        }
        // Keep the indicator at the drop target until the pager takes over.
        snapshotFlow { pagerState.isScrollInProgress }.first { !it }
        if (dragTarget == target) {
            dragPosition = null
            dragTarget = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                    .only(WindowInsetsSides.Horizontal),
            )
            .layout { measurable, constraints ->
                val systemBottom = maxOf(navigationBarBottom, animatedCaptionBarHeight)
                val bottomPadding = when {
                    systemBottom <= 16.dp -> 24.dp
                    systemBottom >= 32.dp -> systemBottom
                    else -> 12.dp + systemBottom
                }.roundToPx()
                val placeable = measurable.measure(constraints.offset(vertical = -bottomPadding))
                layout(placeable.width, constraints.constrainHeight(placeable.height + bottomPadding)) {
                    placeable.placeRelative(0, 0)
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .width(barWidth)
                .dropShadow(FloatingBarShape, FloatingBarShadow),
            shape = FloatingBarShape,
            color = if (blurEnabled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            val backdrop = LocalBlurState.current
            val backdropModifier = if (blurEnabled) {
                Modifier.blurEffect(
                    compensateHorizontalOverscroll = false,
                    compensateVerticalOverscroll = false,
                    useFixedSurfaceBoundsForOverscroll = false,
                )
            } else {
                Modifier
            }
            val indicatorModifier = if (blurEnabled && backdrop != null) {
                Modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    effects = {
                        vibrancy()
                        blur(IndicatorBlurRadius.toPx())
                        lens(
                            refractionHeight = 10.dp.toPx(),
                            refractionAmount = 14.dp.toPx(),
                        )
                    },
                    onDrawSurface = {
                        drawRect(indicatorColor.copy(alpha = 0.5f))
                    },
                )
            } else {
                Modifier.background(indicatorColor, CircleShape)
            }
            Box(
                modifier = backdropModifier
                    .fillMaxWidth()
                    .padding(horizontal = BarHorizontalPadding, vertical = BarVerticalPadding)
                    .height(IntrinsicSize.Min),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(ItemWidth - IndicatorHorizontalInset * 2)
                        .graphicsLayer {
                            val tabWidthPx = ItemWidth.toPx()
                            val insetPx = IndicatorHorizontalInset.toPx()
                            val pagerPosition = pagerState.currentPage + pagerState.currentPageOffsetFraction
                            val position = (dragPosition ?: pagerPosition).coerceIn(0f, items.lastIndex.toFloat())
                            val offset = tabWidthPx * position + insetPx
                            translationX = if (isRtl) -offset else offset
                        }
                        .then(indicatorModifier),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .pointerInput(items, pagerState, isRtl) {
                            if (items.size < 2) return@pointerInput

                            fun positionAt(x: Float): Float {
                                val logicalX = if (isRtl) size.width - x else x
                                val tabWidth = size.width.toFloat() / items.size
                                return (logicalX / tabWidth - 0.5f).coerceIn(0f, items.lastIndex.toFloat())
                            }

                            detectHorizontalDragGestures(
                                onDragStart = { start ->
                                    dragTarget = null
                                    dragPosition = positionAt(start.x)
                                },
                                onDragEnd = {
                                    dragPosition?.roundToInt()?.let { target ->
                                        dragTarget = target
                                        selectPage(target)
                                    }
                                },
                                onDragCancel = {
                                    dragPosition = null
                                },
                                onHorizontalDrag = { change, _ ->
                                    dragPosition = positionAt(change.position.x)
                                },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        FloatingNavigationBarItem(
                            destination = item,
                            selected = index == selectedIndex,
                            onClick = {
                                dragTarget = null
                                dragPosition = null
                                selectPage(index)
                            },
                            modifier = Modifier.weight(1f),
                            badge = { badge(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingNavigationBarItem(
    destination: BottomBarDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val contentColor = when {
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> LocalContentColor.current
    }
    val tint = if (pressed) contentColor.copy(alpha = contentColor.alpha * 0.6f) else contentColor

    Column(
        modifier = modifier
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
            )
            .heightIn(min = ItemHeight)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        BadgedBox(badge = { badge() }) {
            Icon(
                imageVector = if (selected) destination.iconSelected else destination.iconNotSelected,
                contentDescription = null,
                modifier = Modifier.size(IconSize),
                tint = tint,
            )
        }
        Text(
            text = stringResource(destination.label),
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
