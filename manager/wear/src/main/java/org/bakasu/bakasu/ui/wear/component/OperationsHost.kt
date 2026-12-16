package org.bakasu.bakasu.ui.wear.component

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.navigation3.SwipeDismissableSceneStrategy
import kotlin.math.sqrt

@Composable
fun panelReveal(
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
        finishedListener = { if (opening && it == 1f && active) onOpen() },
    )
    return progress
}

@Composable
fun OperationsHint(
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val curvedStyle = TimeTextDefaults.timeTextStyle()
    val textWidth = with(LocalDensity.current) { rememberTimeTextWidth(title).toPx() }
    val roundLength = with(LocalDensity.current) { (textWidth + 3.dp.toPx()).toDp() }
    val squareLength = with(LocalDensity.current) { (textWidth + curvedStyle.lineHeight.toPx()).toDp() }
    if (LocalConfiguration.current.isScreenRound) {
        Canvas(modifier.fillMaxWidth().height(11.dp).graphicsLayer { blendMode = BlendMode.Difference }) {
            val radius = size.width / 2f - 5.5.dp.toPx()
            val sweep = Math.toDegrees((roundLength.toPx() / radius).toDouble()).toFloat()
            drawArc(
                color = Color.White,
                startAngle = -90f - sweep / 2f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(size.width / 2f - radius, 5.5.dp.toPx()),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        return
    }
    val shape = RoundedCornerShape(50)
    Box(
        modifier.padding(top = 4.dp).size(squareLength, 3.dp)
            .graphicsLayer { blendMode = BlendMode.Difference }
            .background(Color.White, shape).border(0.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh, shape),
    )
}

@Composable
fun OperationsHost(
    menuKey: Any?,
    menuOpen: Boolean,
    menuActive: Boolean,
    menuContent: @Composable (onClosing: () -> Unit) -> Unit,
    showHint: Boolean = false,
    revealFromBottom: Boolean = false,
    pullState: MutableFloatState? = null,
    hintRegistry: OperationsHintRegistry? = null,
    hintKey: Any? = null,
    hintActive: Boolean = true,
    content: @Composable () -> Unit,
) {
    val localPull = remember { mutableFloatStateOf(if (menuOpen) 1f else 0f) }
    val pull = pullState ?: localPull
    val hint = remember { OperationsHintState() }
    DisposableEffect(hintRegistry, hintKey, hint) {
        if (hintKey != null) hintRegistry?.register(hintKey, hint, pull)
        onDispose { if (hintKey != null) hintRegistry?.release(hintKey, hint) }
    }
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
        LocalHintState provides hint,
        LocalHintPageActive provides (hintActive && screenActive),
        LocalPanelDismissals provides currentDismissals,
        LocalPanelHosted provides menuOpen,
        LocalPanelPull provides pull,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = screenActive && !menuOpen)) {
                content()
            }
            if (!menuClosed && menuKey != null && (menuOpen || pull.floatValue > 0f)) {
                val stateHolder = rememberSaveableStateHolder()
                val dim = 1f * (pull.floatValue / 1f).coerceIn(0f, 1f)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)).clearAndSetSemantics {})
                Box(
                    Modifier.fillMaxSize().hierarchicalFocusGroup(active = menuActive && screenActive)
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
                    CompositionLocalProvider(LocalHintState provides null, LocalScreenIsActive provides (menuActive && screenActive)) {
                        stateHolder.SaveableStateProvider(menuKey) {
                            menuContent { dismissals++ }
                        }
                    }
                }
            }
            if (showHint) {
                val amount = animatedHintAmount(hint.visible && hintActive && screenActive && !menuOpen && menuKey != null)
                OperationsHintOverlay({ amount.value }, { pull.floatValue }, hint.title)
            }
        }
    }
}

@Composable
fun <T : Any> rememberOperationsSceneStrategy(isUserSwipeEnabled: Boolean): OperationsSceneStrategy<T> = remember(isUserSwipeEnabled) { OperationsSceneStrategy(isUserSwipeEnabled) }

class OperationsSceneStrategy<T : Any>(val isUserSwipeEnabled: Boolean) : SceneStrategy<T> {
    private val delegate = SwipeDismissableSceneStrategy<T>(isUserSwipeEnabled)

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? = with(delegate) { calculateScene(entries) }?.let { OperationsScene(it, isUserSwipeEnabled) }
}

private data class OperationsScene<T : Any>(val delegate: Scene<T>, val isUserSwipeEnabled: Boolean) : Scene<T> by delegate

@Composable
fun OperationsBackHandler(enabled: Boolean, blockRightSwipe: Boolean = false, onBack: () -> Unit) {
    PredictiveBackHandler(enabled && !blockRightSwipe) { progress ->
        progress.collect { }
        onBack()
    }
    val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
    val currentBack by rememberUpdatedState(onBack)
    val handler = remember { OperationsMenuBackHandler { currentBack() } }
    LifecycleStartEffect(enabled && blockRightSwipe, handler) {
        handler.setActive(enabled && blockRightSwipe)
        onStopOrDispose { handler.setActive(false) }
    }
    DisposableEffect(dispatcher, handler) {
        dispatcher.addHandler(handler)
        onDispose { handler.remove() }
    }
}

class OperationsMenuBackHandler(private val onBack: () -> Unit) : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = false) {
    private var rightSwipe = false
    private var menuSession = 0
    private var gestureSession: Int? = null

    fun setActive(active: Boolean) {
        if (!active) menuSession++
        isBackEnabled = active
    }

    override fun onBackStarted(event: NavigationEvent) {
        gestureSession = menuSession
        rightSwipe = event.swipeEdge == NavigationEvent.EDGE_LEFT
    }

    override fun onBackCancelled() {
        gestureSession = null
        rightSwipe = false
    }

    override fun onBackCompleted() {
        val blocked = rightSwipe || !isBackEnabled || (gestureSession != null && gestureSession != menuSession)
        onBackCancelled()
        if (blocked) return
        onBack()
    }
}

class OperationsHintState {
    private var owner: Any? = null
    var visible by mutableStateOf(false)
        private set
    var title by mutableStateOf<String?>(null)
        private set

    fun publish(owner: Any, available: Boolean, atTop: Boolean, busy: Boolean, active: Boolean, title: String?) {
        if (!active) {
            clear(owner)
            return
        }
        this.owner = owner
        this.title = title
        visible = available && atTop && !busy
    }

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        visible = false
    }
}

val LocalHintState = compositionLocalOf<OperationsHintState?> { null }
val LocalHintPageActive = compositionLocalOf { true }

class OperationsHintRegistry {
    class Entry(val state: OperationsHintState, val pull: MutableFloatState)
    private val entries = mutableStateMapOf<Any, Entry>()

    fun register(key: Any, state: OperationsHintState, pull: MutableFloatState) {
        entries[key] = Entry(state, pull)
    }

    fun release(key: Any, state: OperationsHintState) {
        if (entries[key]?.state === state) entries.remove(key)
    }

    operator fun get(key: Any?): Entry? = entries[key]
}

@Composable
fun animatedHintAmount(visible: Boolean): State<Float> = animateFloatAsState(
    if (visible) 1f else 0f,
    animationSpec = if (LocalReduceMotion.current) snap() else tween(240, easing = LinearEasing),
)

@Composable
fun OperationsHintOverlay(amount: () -> Float, pull: () -> Float, title: String?) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        OperationsHint(
            Modifier.graphicsLayer {
                val progress = pull().coerceIn(0f, 1f)
                val visibility = amount()
                alpha = visibility * (1f - progress)
                translationY = sqrt(progress) * 20.dp.toPx() - (1f - visibility) * 8.dp.toPx()
            },
            title = title,
        )
    }
}
