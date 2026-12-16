package org.bakasu.bakasu.ui.wear.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.CurvedAlignment
import androidx.wear.compose.foundation.CurvedModifier
import androidx.wear.compose.foundation.curvedBox
import androidx.wear.compose.foundation.curvedComposable
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.weight
import androidx.wear.compose.material3.HorizontalPageIndicator as MaterialHorizontalPageIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.PageIndicatorDefaults
import androidx.wear.compose.material3.ScrollIndicator as MaterialScrollIndicator
import androidx.wear.compose.material3.ScrollIndicatorDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText as MaterialTimeText
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.curvedText
import androidx.wear.compose.material3.timeTextCurvedText
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R

data class TimeOptions(val mode: String = "time", val immersive: Boolean = false)
val LocalTimeOptions = staticCompositionLocalOf { TimeOptions() }

private val LocalTimeTitleBottom = compositionLocalOf<MutableState<Float?>?> { null }

@Composable
fun TimeTitleLayout(pageKey: Any?, content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val mode = LocalTimeOptions.current.mode
    val bottom = remember(pageKey, configuration, density, mode) { mutableStateOf<Float?>(null) }
    CompositionLocalProvider(LocalTimeTitleBottom provides bottom, content = content)
}

@Composable
fun TimeText(title: String = stringResource(R.string.home), forceTime: Boolean = false) {
    val options = LocalTimeOptions.current.let { if (forceTime) it.copy(mode = "time") else it }
    val titleBottom = LocalTimeTitleBottom.current
    DisposableEffect(titleBottom, title, options.mode) {
        onDispose { titleBottom?.value = null }
    }
    if (options.mode == "hidden") return
    val background = if (options.immersive) Color.Transparent else TimeTextDefaults.backgroundColor()
    val curvedStyle = TimeTextDefaults.timeTextStyle()
    if (LocalConfiguration.current.isScreenRound) {
        MaterialTimeText(backgroundColor = background) { time ->
            if (options.mode == "title") {
                curvedBox(
                    modifier = CurvedModifier.weight(1f),
                    radialAlignment = CurvedAlignment.Radial.Inner,
                    angularAlignment = CurvedAlignment.Angular.End,
                ) {
                    curvedText(title, style = curvedStyle, overflow = TextOverflow.Ellipsis)
                    curvedComposable {
                        Box(Modifier.size(0.dp).onGloballyPositioned { titleBottom?.value = it.positionInRoot().y })
                    }
                }
            } else {
                timeTextCurvedText(time)
            }
        }
    } else {
        val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
        Box(Modifier.fillMaxWidth().padding(TimeTextDefaults.ContentPadding), contentAlignment = Alignment.TopCenter) {
            Text(
                if (options.mode == "title") title else time,
                style = flatTimeTextStyle(),
                color = curvedStyle.color,
                modifier = Modifier.background(background, CircleShape)
                    .padding(horizontal = with(LocalDensity.current) { curvedStyle.lineHeight.toDp() / 2 }).then(
                        if (options.mode == "title") {
                            Modifier.onGloballyPositioned { titleBottom?.value = it.boundsInRoot().bottom }.semantics { heading() }
                        } else {
                            Modifier.clearAndSetSemantics {}
                        },
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun flatTimeTextStyle(): TextStyle {
    val curvedStyle = TimeTextDefaults.timeTextStyle()
    return MaterialTheme.typography.labelSmall.copy(
        fontSize = curvedStyle.fontSize,
        fontFamily = curvedStyle.fontFamily,
        fontWeight = curvedStyle.fontWeight,
        letterSpacing = curvedStyle.letterSpacing,
        lineHeight = curvedStyle.lineHeight,
    )
}

@Composable
fun rememberTimeTextWidth(title: String? = null): Dp {
    val options = LocalTimeOptions.current
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val measurer = rememberTextMeasurer()
    val style = flatTimeTextStyle()
    return with(LocalDensity.current) {
        measurer.measure(
            text = AnnotatedString(if (options.mode == "title" && title != null) title else time),
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        ).size.width.toDp()
    }
}

@Composable
fun HorizontalPageIndicator(state: PagerState) {
    val pageCount = state.pageCount
    if (pageCount <= 1) return
    if (LocalConfiguration.current.isScreenRound) {
        MaterialHorizontalPageIndicator(state)
        return
    }

    val indicators = remember(state, pageCount) { PageIndicatorLayout(state, pageCount) }
    val dotModifier = Modifier.background(PageIndicatorDefaults.unselectedColor, CircleShape)
    Layout(
        modifier = Modifier.padding(bottom = 2.dp).size(width = indicators.width, height = 12.dp)
            .background(PageIndicatorDefaults.backgroundColor, CircleShape).clearAndSetSemantics {},
        content = {
            repeat(pageCount) { Spacer(dotModifier) }
            Spacer(Modifier.background(PageIndicatorDefaults.selectedColor, CircleShape))
        },
        measurePolicy = indicators,
    )
}

private class PageIndicatorLayout(private val state: PagerState, private val pageCount: Int) : MeasurePolicy {
    private val dotSize = 6.dp
    private val step = dotSize + 4.dp
    val width = step * pageCount + 2.dp

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val stride = step.toPx()
        val dot = dotSize.roundToPx()
        val dots = List(pageCount) { measurables[it].measure(Constraints.fixed(dot, dot)) }
        val inset = (constraints.maxWidth - (pageCount - 1) * stride - dot) / 2f
        val y = (constraints.maxHeight - dot) / 2
        return layout(constraints.maxWidth, constraints.maxHeight) {
            val position = (state.currentPage + state.currentPageOffsetFraction).coerceIn(0f, pageCount - 1f)
            for (index in 0 until pageCount) {
                val distance = index - position
                val shrink = ((0.9f - abs(distance)) / 0.3f).coerceIn(0f, 1f)
                val x = inset + (index + distance.sign * shrink / 3f) * stride
                val scale = 1f - shrink
                placeIndicator(dots[index], x.roundToInt(), y, scale, (scale * 2f).coerceAtMost(1f))
            }

            val page = position.toInt()
            val progress = (position - page) * 2f
            val start = page + (progress - 1f).coerceAtLeast(0f)
            val end = page + progress.coerceAtMost(1f)
            val selectedWidth = dot + ((end - start) * stride).roundToInt()
            measurables.last().measure(Constraints.fixed(selectedWidth, dot)).placeRelative((inset + start * stride).roundToInt(), y)
        }
    }
}

@Composable
fun ScrollIndicator(state: TransformingLazyColumnState) {
    if (LocalConfiguration.current.isScreenRound) {
        val reverseLayout by produceState(false, state) {
            snapshotFlow { state.layoutInfo.reverseLayout }.collect { value = it }
        }
        MaterialScrollIndicator(state, reverseDirection = reverseLayout)
        return
    }

    val colors = ScrollIndicatorDefaults.colors()
    val strokeWidth = if (LocalWindowInfo.current.containerDpSize.width >= 225.dp) 6.dp else 5.dp
    val thumb = remember(state) { ScrollThumb() }
    LaunchedEffect(state, LocalDensity.current) { thumb.observe(state) }

    Layout(
        modifier = Modifier.padding(end = 2.dp).size(strokeWidth, 50.dp + strokeWidth).clearAndSetSemantics {},
        content = {
            Spacer(Modifier.background(colors.trackColor, CircleShape))
            Spacer(Modifier.background(colors.indicatorColor, CircleShape))
            Spacer(Modifier.background(colors.trackColor, CircleShape))
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val gap = 3.dp.toPx() + width
        val length = 50.dp.toPx() + gap
        val top = (constraints.maxHeight - length) / 2f
        layout(width, constraints.maxHeight) {
            val height = thumb.fraction.value * length
            if (height <= 0f) return@layout
            val before = thumb.position.value * (length - height)
            placeSegment(children[0], width, top, before, gap)
            placeSegment(children[1], width, top + before, height, gap)
            placeSegment(children[2], width, top + before + height, length - before - height, gap)
        }
    }
}

private class ScrollThumb {
    val position = Animatable(0f)
    val fraction = Animatable(0f)

    suspend fun observe(state: TransformingLazyColumnState) = coroutineScope {
        var itemCount = 0
        var viewport = IntSize.Zero
        snapshotFlow { if (state.canScrollBackward || state.canScrollForward) state.layoutInfo else null }.collect { info ->
            if (info == null || info.visibleItems.isEmpty() || info.viewportSize.height <= 0) {
                position.stop()
                fraction.snapTo(0f)
                return@collect
            }

            val first = info.visibleItems.first()
            val last = info.visibleItems.last()
            val startPadding = if (first.index == 0) info.beforeContentPadding else 0
            val endPadding = if (last.index == info.totalItemsCount - 1) info.afterContentPadding else 0
            val start = first.index - (first.offset - startPadding).coerceAtMost(0).toFloat() /
                (first.transformedHeight + startPadding).coerceAtLeast(1)
            val end = last.index + (info.viewportSize.height - last.offset)
                .coerceIn(0, last.transformedHeight + endPadding).toFloat() /
                (last.transformedHeight + endPadding).coerceAtLeast(1)
            val remaining = start + info.totalItemsCount - end
            val progress = when {
                !state.canScrollBackward -> 0f
                !state.canScrollForward -> 1f
                remaining <= 0f -> 0f
                else -> (start / remaining).coerceIn(0f, 1f)
            }
            val target = if (info.reverseLayout) 1f - progress else progress
            val initial = fraction.value == 0f
            val spec = ScrollIndicatorDefaults.PositionAnimationSpec
            if (initial) position.snapTo(target)
            if (target != position.targetValue) this@coroutineScope.launch { position.animateTo(target, spec) }

            if (!initial && itemCount == info.totalItemsCount && viewport == info.viewportSize) return@collect
            itemCount = info.totalItemsCount
            viewport = info.viewportSize
            val size = ((end - start) / itemCount.coerceAtLeast(1)).coerceIn(0.3f, 0.7f)
            if (initial) fraction.snapTo(size) else this@coroutineScope.launch { fraction.animateTo(size, spec) }
        }
    }
}

private fun Placeable.PlacementScope.placeSegment(child: Measurable, width: Int, start: Float, length: Float, gap: Float) {
    if (length <= 0f) return
    val height = width + (length - gap).coerceAtLeast(0f).roundToInt()
    val y = (start + (length - height) / 2f).roundToInt()
    val scale = (length / gap).coerceAtMost(1f)
    placeIndicator(child.measure(Constraints.fixed(width, height)), 0, y, scale, scale)
}

private fun Placeable.PlacementScope.placeIndicator(child: Placeable, x: Int, y: Int, scale: Float, opacity: Float) {
    if (scale <= 0f) return
    if (scale == 1f) {
        child.placeRelative(x, y)
        return
    }
    child.placeRelativeWithLayer(x, y) {
        scaleX = scale
        scaleY = scale
        alpha = opacity
    }
}
