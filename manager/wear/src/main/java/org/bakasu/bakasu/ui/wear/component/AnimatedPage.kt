package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.material3.AnimatedPage as MaterialAnimatedPage
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.PagerScaffoldDefaults
import kotlin.math.absoluteValue

@Composable
fun <T : Any> WearHorizontalPager(pagerState: PagerState, pages: List<T>, content: @Composable (T) -> Unit) {
    HorizontalPagerScaffold(
        pagerState = pagerState,
        pageIndicator = {
            val pull = LocalPanelPull.current
            Box(Modifier.graphicsLayer { alpha = 1f - pull.floatValue }) {
                HorizontalPageIndicator(pagerState)
            }
        },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { pages[it] },
            flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(pagerState),
        ) { page ->
            AnimatedPage(pageIndex = page, pagerState = pagerState) {
                content(pages[page])
            }
        }
    }
}

@Composable
fun AnimatedPage(
    pageIndex: Int,
    pagerState: PagerState,
    contentScrimColor: Color = MaterialTheme.colorScheme.background,
    content: @Composable () -> Unit,
) {
    if (LocalConfiguration.current.isScreenRound) {
        MaterialAnimatedPage(pageIndex, pagerState, contentScrimColor, content)
        return
    }
    val reduceMotion = LocalReduceMotion.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val orientation = remember(pagerState) { pagerState.layoutInfo.orientation }
    val windowSize = LocalWindowInfo.current.containerDpSize
    val extent = if (orientation == Orientation.Horizontal) windowSize.width else windowSize.height
    val intervals = (extent.value / 2).toInt().coerceAtLeast(1)
    val offsetFraction by remember(pagerState, intervals) {
        derivedStateOf { (pagerState.currentPageOffsetFraction * intervals).toInt() / intervals.toFloat() }
    }
    fun transitionFraction(): Float = if (pageIndex == pagerState.currentPage) offsetFraction.absoluteValue else 1f - offsetFraction.absoluteValue

    val motionModifier = if (reduceMotion) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            val direction = if (isRtl) -1 else 1
            val offset = offsetFraction
            val isCurrentPage = pageIndex == pagerState.currentPage
            val anchorRight = (direction * offset > 0 && isCurrentPage) || (direction * offset < 0 && !isCurrentPage)
            val pivot = if (anchorRight) 1f else 0f
            transformOrigin = if (orientation == Orientation.Horizontal) TransformOrigin(pivot, 0.5f) else TransformOrigin(0.5f, pivot)
            val scale = lerp(1f, 0.55f, transitionFraction())
            scaleX = scale
            scaleY = scale
        }
    }
    Box(motionModifier.clipToBounds()) {
        content()
        if (contentScrimColor.isSpecified) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer { alpha = lerp(0f, 0.5f, transitionFraction()) }
                    .background(contentScrimColor),
            )
        }
    }
}
