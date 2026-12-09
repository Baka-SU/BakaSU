package org.bakasu.bakasu.ui.wear.component

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeTextDefaults

/** The list and native WebView use the same finger-following reveal and release animation. */
@Composable
internal fun wearPanelReveal(
    pullPixels: Float,
    height: Float,
    opening: Boolean,
    dragging: Boolean,
    hosted: Boolean,
    dismissed: Boolean,
    active: Boolean,
    onOpen: () -> Unit,
): Float {
    val progress by animateFloatAsState(
        targetValue = when {
            dismissed -> 0f
            opening -> 1f
            else -> (pullPixels / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        },
        animationSpec = if (LocalReduceMotion.current || dragging || hosted || dismissed || (pullPixels > 0f && !opening)) snap() else tween(180),
        label = "wear-panel-reveal",
        finishedListener = { if (opening && it == 1f && active) onOpen() },
    )
    return progress
}

internal fun wearPanelPageScale(progress: Float): Float = 1f - 0.12f * progress.coerceIn(0f, 1.2f)

private val WearOperationsHintTop = 4.dp
private val WearOperationsHintHeight = 3.dp
internal val WearOperationsHintSpace = WearOperationsHintTop + WearOperationsHintHeight

/** How far the hint sinks while the page follows the finger. */
internal val WearOperationsHintFollow = 20.dp

/** How far the hint lifts while paging to a page without an operations menu. */
internal val WearOperationsHintExit = 8.dp

@Composable
internal fun WearOperationsHint(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface, title: String? = null) {
    val configuration = LocalConfiguration.current
    // Measure the string the time slot actually shows, so the hint matches the time pill's length
    // on both screen shapes: same text, same style, plus the pill's half-line-height padding.
    val curvedStyle = TimeTextDefaults.timeTextStyle()
    val textWidth = with(LocalDensity.current) { rememberWearTimeTextWidth(title).toPx() }
    val roundLength = with(LocalDensity.current) { (textWidth + 3.dp.toPx()).toDp() }
    val squareLength = with(LocalDensity.current) { (textWidth + curvedStyle.lineHeight.toPx()).toDp() }
    if (configuration.isScreenRound) {
        // Sit on the same circle as the curved time text, as a short rounded arc.
        val stroke = WearOperationsHintHeight
        val top = WearOperationsHintTop
        // Difference blending keeps it legible over black and white canvases, inverting as the
        // background slides underneath it.
        Canvas(modifier.fillMaxWidth().height(top + stroke + top).graphicsLayer { blendMode = BlendMode.Difference }) {
            val radius = (configuration.screenWidthDp.dp / 2).toPx() - top.toPx() - stroke.toPx() / 2f
            val sweep = Math.toDegrees((roundLength.toPx() / radius).toDouble()).toFloat()
            drawArc(
                color = Color.White,
                startAngle = -90f - sweep / 2f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(size.width / 2f - radius, (top + stroke / 2f).toPx()),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round),
            )
        }
        return
    }
    val shape = RoundedCornerShape(50)
    Box(
        modifier.padding(top = WearOperationsHintTop).size(squareLength, WearOperationsHintHeight)
            .graphicsLayer { blendMode = BlendMode.Difference }
            .background(Color.White, shape).border(0.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh, shape).testTag("wear-menu-hint"),
    )
}

/** Keeps a menu in its owning navigation entry, including while that entry animates away. */
@Composable
internal fun WearOperationsHost(
    menuKey: Any?,
    menuOpen: Boolean,
    menuActive: Boolean,
    menuContent: @Composable (onClosing: () -> Unit) -> Unit,
    hintColor: Color = MaterialTheme.colorScheme.onSurface,
    showHint: Boolean = false,
    revealFromBottom: Boolean = false,
    pullState: MutableFloatState? = null,
    content: @Composable () -> Unit,
) {
    val localPull = remember { mutableFloatStateOf(if (menuOpen) 1f else 0f) }
    // A host outside this one (the scaffold's title hint) can observe the same reveal.
    val pull = pullState ?: localPull
    var dismissals by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(menuOpen) }
    val menuClosed = wasOpen && !menuOpen
    val currentDismissals = if (menuClosed) dismissals + 1 else dismissals
    LaunchedEffect(menuOpen) {
        if (wasOpen && !menuOpen) {
            pull.floatValue = 0f
            dismissals++
        }
        wasOpen = menuOpen
    }
    var height by remember { mutableFloatStateOf(1f) }
    val screenActive = LocalScreenIsActive.current
    CompositionLocalProvider(
        LocalWearPanelDismissals provides currentDismissals,
        LocalWearPanelHosted provides menuOpen,
        LocalWearPanelPull provides pull,
    ) {
        Box(Modifier.fillMaxSize()) {
            // A preview must leave crown focus on its page until the menu finishes opening.
            Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = screenActive && !menuOpen)) {
                content()
            }
            if (showHint && menuKey != null && !menuOpen && screenActive) {
                WearOperationsHint(Modifier.align(Alignment.TopCenter), color = hintColor)
            }
            if (!menuClosed && menuKey != null && (menuOpen || pull.floatValue > 0f)) {
                // Keep position while a child page covers the menu, but discard it when the reveal ends.
                val stateHolder = rememberSaveableStateHolder()
                val dim = WearPanelMaxDim * (pull.floatValue / WearPanelDimReach).coerceIn(0f, 1f)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)).clearAndSetSemantics {})
                Box(
                    Modifier.fillMaxSize().testTag("wear-operations-menu").hierarchicalFocusGroup(active = menuActive && screenActive)
                        // Keep horizontal back and its haptics local to the active menu.
                        .then(
                            if (menuActive && screenActive) {
                                Modifier.pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, _ -> change.consume() }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .onSizeChanged { height = it.height.toFloat() }
                        .graphicsLayer {
                            translationY = if (menuOpen) 0f else (pull.floatValue - 1f) * height * if (revealFromBottom) -1f else 1f
                        }
                        .clipToBounds().then(if (menuActive) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    CompositionLocalProvider(LocalScreenIsActive provides (menuActive && screenActive)) {
                        stateHolder.SaveableStateProvider(menuKey) {
                            menuContent { dismissals++ }
                        }
                    }
                }
            }
        }
    }
}

/** Close only after a completed back gesture; cancellation leaves the menu open. */
@Composable
internal fun WearOperationsBackHandler(enabled: Boolean, onBack: () -> Unit) {
    PredictiveBackHandler(enabled) { progress ->
        progress.collect { }
        onBack()
    }
}
