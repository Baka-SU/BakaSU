package org.bakasu.bakasu.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bakasu.bakasu.ui.component.liquid.InnerShadow
import org.bakasu.bakasu.ui.component.liquid.innerShadow
import org.bakasu.bakasu.ui.component.liquid.lens
import org.bakasu.bakasu.ui.component.liquid.rememberCombinedBackdrop
import org.bakasu.bakasu.ui.component.liquid.vibrancy
import org.bakasu.bakasu.ui.component.miuix.animation.InteractiveHighlight
import org.bakasu.bakasu.ui.screen.BottomBarDestination
import org.bakasu.bakasu.ui.theme.blurEffect
import org.bakasu.bakasu.ui.util.LocalBlurState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.material.sensor.rememberDeviceTilt

private val FloatingBarShape = RoundedCornerShape(50.dp)
private val FloatingBarShadow = Shadow(radius = 10.dp, color = Color.Black, alpha = 0.2f)
private val BarHorizontalPadding = 4.dp
private val BarVerticalPadding = 4.dp
private val ItemWidth = 76.dp
private val ItemHeight = 56.dp
private val IndicatorHorizontalInset = 2.dp
private val IndicatorBlurRadius = 12.dp
private val IconSize = 24.dp
private val IndicatorMoveSpring = spring(
    dampingRatio = 0.9f,
    stiffness = 700f,
    visibilityThreshold = 0.001f,
)

@Composable
internal fun FloatingNavigationBar(
    items: List<BottomBarDestination>,
    selectedIndex: Int,
    pagerState: PagerState,
    onPageSelected: (Int) -> Unit,
    blurEnabled: Boolean,
    liquidGlass: Boolean,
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
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val scope = rememberCoroutineScope()
    val dragAnimatable = remember(items, pagerState) { Animatable(0f) }
    var dragActive by remember(items, pagerState) { mutableStateOf(false) }
    var dragTarget by remember(items, pagerState) { mutableStateOf<Int?>(null) }
    var touchTarget by remember(items, pagerState) { mutableStateOf<Float?>(null) }

    LaunchedEffect(items, pagerState, dragTarget) {
        val target = dragTarget ?: return@LaunchedEffect
        dragAnimatable.animateTo(target.toFloat(), IndicatorMoveSpring)
        snapshotFlow { pagerState.currentPage == target && !pagerState.isScrollInProgress }.first { it }
        if (dragTarget == target) {
            dragActive = false
            dragTarget = null
            touchTarget = null
        }
    }

    val position = {
        (if (dragActive) dragAnimatable.value else pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, items.lastIndex.toFloat())
    }
    val tabs: @Composable (Modifier, MutableInteractionSource?) -> Unit = { rowModifier, glassInteractions ->
        Row(
            modifier = rowModifier
                .fillMaxWidth()
                .selectableGroup()
                .pointerInput(items, pagerState, isRtl) {
                    if (items.size < 2) return@pointerInput

                    fun animateToTouch(x: Float, snapCurrent: Boolean = false) {
                        val logicalX = if (isRtl) size.width - x else x
                        val tabWidth = size.width.toFloat() / items.size
                        val targetPosition = (logicalX / tabWidth - 0.5f).coerceIn(0f, items.lastIndex.toFloat())
                        if (!snapCurrent && targetPosition == touchTarget) return
                        val initialPosition = if (snapCurrent) position() else null
                        touchTarget = targetPosition
                        dragActive = true
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            if (initialPosition != null) dragAnimatable.snapTo(initialPosition)
                            dragAnimatable.animateTo(targetPosition, IndicatorMoveSpring)
                        }
                    }

                    fun cancelDrag() {
                        if (dragTarget == null) {
                            dragTarget = currentSelectedIndex.coerceIn(0, items.lastIndex)
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        dragTarget = null
                        animateToTouch(down.position.x, snapCurrent = true)

                        var pointerId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                cancelDrag()
                                break
                            }
                            if (change.changedToUpIgnoreConsumed()) {
                                val nextPointer = event.changes.firstOrNull { it.pressed }
                                if (nextPointer != null) {
                                    pointerId = nextPointer.id
                                    animateToTouch(nextPointer.position.x)
                                    continue
                                }
                                if (change.changedToUp()) {
                                    touchTarget?.roundToInt()?.let { target ->
                                        dragTarget = target
                                        selectPage(target)
                                    }
                                } else {
                                    cancelDrag()
                                }
                                break
                            }
                            if (!change.pressed) {
                                cancelDrag()
                                break
                            }
                            animateToTouch(change.position.x)
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                FloatingNavigationBarItem(
                    destination = item,
                    selected = index == selectedIndex,
                    glassInteractions = glassInteractions,
                    onClick = {
                        dragTarget = if (dragActive) index else null
                        selectPage(index)
                    },
                    modifier = Modifier.weight(1f),
                    badge = { badge(item) },
                )
            }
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
        val backdrop = LocalBlurState.current?.takeIf { blurEnabled && isRuntimeShaderSupported() }
        if (liquidGlass && backdrop != null) {
            val moving by remember(pagerState, items) {
                derivedStateOf {
                    if (dragActive) {
                        val target = dragTarget
                        target == null || abs(dragAnimatable.value - target) > 0.06f
                    } else {
                        pagerState.currentPage != currentSelectedIndex ||
                            (pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) > 0.06f)
                    }
                }
            }
            LiquidGlassBar(
                backdrop = backdrop,
                tabCount = items.size,
                position = { if (isRtl) -position() else position() },
                moving = moving,
                modifier = Modifier.width(barWidth),
                tabs = tabs,
            )
            return@Box
        }

        Surface(
            modifier = Modifier
                .width(barWidth)
                .dropShadow(FloatingBarShape, FloatingBarShadow),
            shape = FloatingBarShape,
            color = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            val backdropModifier = if (backdrop != null) {
                Modifier.blurEffect(
                    compensateHorizontalOverscroll = false,
                    compensateVerticalOverscroll = false,
                    useFixedSurfaceBoundsForOverscroll = false,
                )
            } else {
                Modifier
            }
            val indicatorModifier = if (backdrop != null) {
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
                            val offset = tabWidthPx * position() + insetPx
                            translationX = if (isRtl) -offset else offset
                        }
                        .then(indicatorModifier),
                )
                tabs(Modifier, null)
            }
        }
    }
}

@Composable
private fun LiquidGlassBar(
    backdrop: Backdrop,
    tabCount: Int,
    position: () -> Float,
    moving: Boolean,
    modifier: Modifier = Modifier,
    tabs: @Composable (Modifier, MutableInteractionSource?) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val active = pressed || moving
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (active) {
            spring(dampingRatio = 0.75f, stiffness = 500f)
        } else {
            spring(dampingRatio = 0.9f, stiffness = 850f)
        },
        label = "liquidGlassPress",
    )
    val scope = rememberCoroutineScope()
    val highlight = remember(scope) { InteractiveHighlight(scope) }
    val surface = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.4f)
    val shade = if (surface.luminance() < 0.5f) Color.White else Color.Black
    val tabLayer = rememberLayerBackdrop()
    val combined = rememberCombinedBackdrop(backdrop, tabLayer)
    val tilt = rememberDeviceTilt()
    val angle by remember(tilt) {
        derivedStateOf {
            val gravity = tilt.value
            val x = gravity.gravityX
            val y = gravity.gravityY
            val step = (PI / 60).toFloat()
            if (x * x + y * y > 0.01f) (atan2(y, x) / step).roundToInt() * step else (-PI / 2).toFloat()
        }
    }

    fun edge(offset: Float) = EdgeStroke(
        width = 1.dp,
        bevel = 2.dp,
        color = Color.White.copy(alpha = 0.12f),
        primary = EdgeLightSource(0.5f + cos(angle + offset), 0.7f + sin(angle + offset), -0.05f),
        secondary = EdgeLightSource(0.5f, 0.8f, -0.5f, intensity = 0.4f),
        peak = EdgePeak.Dual,
    )
    val barEdge by remember(tilt) { derivedStateOf { edge((-PI / 4).toFloat()) } }
    val lensEdge by remember(tilt) { derivedStateOf { edge((PI / 2).toFloat()) } }

    Box(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .graphicsLayer {
                val scale = 1f + 16.dp.toPx() * progress / size.width.coerceAtLeast(1f)
                scaleX = scale
                scaleY = scale
            }
            .dropShadow(CircleShape, FloatingBarShadow),
        contentAlignment = Alignment.CenterStart,
    ) {
        tabs(
            Modifier
                .layerBackdrop(tabLayer)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    effects = {
                        padding = maxOf(padding, 40.dp.toPx())
                        vibrancy()
                        blur(4.dp.toPx())
                        lens(refractionHeight = 24.dp.toPx(), refractionAmount = 24.dp.toPx())
                    },
                    onDrawSurface = { drawRect(surface) },
                    onDrawFront = { drawEdgeStroke(CircleShape, barEdge, alpha = 0.75f) },
                )
                .then(highlight.modifier)
                .then(highlight.gestureModifier)
                .padding(horizontal = BarHorizontalPadding, vertical = BarVerticalPadding),
            interactions,
        )
        Box(
            modifier = Modifier
                .padding(horizontal = BarHorizontalPadding, vertical = BarVerticalPadding)
                .fillMaxHeight()
                .fillMaxWidth(1f / tabCount)
                .graphicsLayer { translationX = size.width * position() }
                .drawBackdrop(
                    backdrop = combined,
                    shape = { CircleShape },
                    effects = {
                        val amount = progress.coerceIn(0f, 1f)
                        lens(
                            refractionHeight = 10.dp.toPx() * amount,
                            refractionAmount = 14.dp.toPx() * amount,
                            depthEffect = true,
                            chromaticAberration = 0.5f,
                        )
                    },
                    layerBlock = {
                        scaleX = 1f + 0.32f * progress
                        scaleY = 1f + 0.39f * progress
                    },
                    onDrawSurface = {
                        val amount = progress.coerceIn(0f, 1f)
                        drawRect(shade, alpha = 0.1f * (1f - amount))
                        drawRect(Color.Black, alpha = 0.03f * amount)
                    },
                    onDrawFront = {
                        if (progress > 0f) drawEdgeStroke(CircleShape, lensEdge, alpha = progress.coerceAtMost(1f))
                    },
                )
                .innerShadow(CircleShape) {
                    val amount = progress.coerceIn(0f, 1f)
                    if (amount == 0f) null else InnerShadow(radius = 8.dp * amount, alpha = amount)
                },
        )
    }
}

@Composable
private fun FloatingNavigationBarItem(
    destination: BottomBarDestination,
    selected: Boolean,
    glassInteractions: MutableInteractionSource?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: @Composable () -> Unit,
) {
    val interactionSource = glassInteractions ?: remember { MutableInteractionSource() }
    val pressed = glassInteractions == null && interactionSource.collectIsPressedAsState().value
    val contentColor = when {
        glassInteractions != null && selected -> MaterialTheme.colorScheme.primary
        glassInteractions != null -> MaterialTheme.colorScheme.onSurface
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
