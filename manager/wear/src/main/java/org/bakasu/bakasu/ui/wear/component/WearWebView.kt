package org.bakasu.bakasu.ui.wear.component

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.delay
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.wear.R as WearR
import org.json.JSONObject

/** Uses the full display; inward drags from the round edge reveal one fixed page corner. */
@Composable
internal fun WearWebView(
    webView: WebView,
    onExit: () -> Unit,
    onBackChanged: ((() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val round = LocalConfiguration.current.isScreenRound
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val screenActive = enabled && LocalScreenIsActive.current && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val colors = MaterialTheme.colorScheme
    var lightBackground by remember(webView) { mutableStateOf(false) }
    LaunchedEffect(webView, screenActive) {
        while (screenActive) {
            webView.evaluateJavascript(
                """(() => {
                    const nodes = [document.documentElement, document.body].filter(Boolean);
                    const luminance = nodes.map(node => {
                        const rgba = getComputedStyle(node).backgroundColor.match(/[\d.]+/g)?.map(Number);
                        if (!rgba || (rgba[3] ?? 1) === 0) return null;
                        return (rgba[0] * .2126 + rgba[1] * .7152 + rgba[2] * .0722) / 255;
                    }).filter(value => value !== null);
                    return luminance.length ? luminance.reduce((a,b) => a+b) / luminance.length : 0;
                })()
                """.trimIndent(),
            ) { lightBackground = (it.toFloatOrNull() ?: 0f) > 0.5f }
            delay(1000)
        }
    }
    val hintColor by animateColorAsState(
        if (lightBackground) colors.background else colors.onSurface,
        animationSpec = if (LocalReduceMotion.current) snap() else tween(200),
        label = "web-menu-hint-color",
    )
    var scaleIndex by remember(webView) { mutableIntStateOf(0) }
    var textPercent by remember(webView) { mutableIntStateOf(webView.settings.textZoom) }
    var resetPosition by remember(webView) { mutableIntStateOf(0) }
    var toolsOpen by remember(webView) { mutableStateOf(false) }
    val scale = listOf(WebPageBaseScale, 0.8f, 1f)[scaleIndex]
    val scalePercent = listOf(100, 133, 167)[scaleIndex]
    SideEffect { webView.settings.textZoom = textPercent }
    val toolsLabel = stringResource(WearR.string.wear_web_tools)
    val back: () -> Unit = {
        when {
            toolsOpen -> toolsOpen = false
            webView.canGoBack() -> webView.goBack()
            else -> onExit()
        }
    }
    val currentBack by rememberUpdatedState(back)
    val currentOnBackChanged by rememberUpdatedState(onBackChanged)
    DisposableEffect(webView) {
        currentOnBackChanged { currentBack() }
        onDispose { currentOnBackChanged(null) }
    }
    WearOperationsBackHandler(screenActive, blockRightSwipe = toolsOpen) { currentBack() }
    ScreenScaffold(
        modifier = modifier.imePadding(),
        contentPadding = PaddingValues(0.dp),
        timeText = {},
        overscrollEffect = null,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).clipToBounds()) {
            WearOperationsHost(
                menuKey = "web-tools",
                hintColor = hintColor,
                showHint = true,
                menuOpen = toolsOpen,
                menuActive = toolsOpen && screenActive,
                hintActive = screenActive,
                menuContent = { onClosing ->
                    val actions = listOf(
                        WearR.string.wear_web_reset to WearIconAction(Icons.Rounded.CenterFocusStrong, stringResource(WearR.string.wear_web_reset), {
                            resetPosition++
                            scaleIndex = 0
                            toolsOpen = false
                        }),
                        WearR.string.wear_web_scale to WearIconAction(Icons.Rounded.ZoomIn, stringResource(WearR.string.wear_web_scale, scalePercent), {
                            scaleIndex = (scaleIndex + 1) % 3
                        }),
                        WearR.string.wear_web_text_scale to WearIconAction(Icons.Rounded.TextFields, stringResource(WearR.string.wear_web_text_scale, textPercent), {
                            textPercent = if (textPercent >= 150) 100 else textPercent + 25
                        }),
                    )
                    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = actions.size)
                    WearList(onClosePanel = { toolsOpen = false }, onPanelClosing = onClosing, listState = listState) { spec ->
                        item { WearPageHeader(spec, toolsLabel) }
                        SegmentedColumn(actions, { it.first }) { (_, action) ->
                            WearSettingsJumpPageWidget(spec, action.label, action.onClick, icon = action.icon)
                        }
                    }
                },
            ) {
                key(webView) {
                    WearWebViewContent(webView, scale, round, resetPosition, screenActive, toolsOpen, toolsLabel) { toolsOpen = true }
                }
            }
        }
    }
}

@Composable
private fun WearWebViewContent(
    webView: WebView,
    scale: Float,
    round: Boolean,
    reset: Int,
    active: Boolean,
    toolsOpen: Boolean,
    toolsLabel: String,
    onOpen: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var cornerFeedback by remember(webView) { mutableIntStateOf(0) }
    var feedbackCorner by remember(webView) { mutableStateOf(WebCorner.Default) }
    val edgeAlpha = remember(webView) { Animatable(0f) }
    LaunchedEffect(cornerFeedback) {
        if (cornerFeedback > 0) {
            edgeAlpha.snapTo(1f)
            edgeAlpha.animateTo(0f, tween(350))
        }
    }
    var viewport by remember(webView) { mutableStateOf<WearWebViewViewport?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hint = LocalWearHintState.current
    val hintOwner = remember(webView) { Any() }
    var hintScroll by remember(webView) { mutableStateOf<Pair<String?, Boolean>?>(null) }
    DisposableEffect(viewport, active, toolsOpen) {
        onDispose {
            viewport?.cancelHintObservation()
            hint?.clear(hintOwner)
        }
    }
    LaunchedEffect(viewport, active, toolsOpen) {
        hintScroll = null
        while (active && !toolsOpen) {
            val url = webView.url
            if (hintScroll?.first != url) hintScroll = null
            viewport?.queryHintTop { top ->
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) hintScroll = url to top
            }
            delay(150)
        }
    }
    val hintAtTop = hintScroll?.let { it.first == webView.url && it.second } == true
    SideEffect {
        hint?.publish(
            hintOwner,
            available = true,
            atTop = hintAtTop,
            busy = false,
            active = active && !toolsOpen,
            title = null,
        )
    }
    var height by remember { mutableFloatStateOf(1f) }
    var pull by remember { mutableFloatStateOf(0f) }
    var opening by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val dismissals = LocalWearPanelDismissals.current
    var lastDismissal by remember { mutableIntStateOf(dismissals) }
    val dismissed = lastDismissal != dismissals
    val panelPull = LocalWearPanelPull.current
    val progress = wearPanelReveal(pull, height, opening, dragging, toolsOpen, dismissed, active, onOpen)
    val reveal = if (toolsOpen) {
        panelPull.floatValue
    } else if (dismissed) {
        0f
    } else {
        progress
    }
    SideEffect { if (!toolsOpen && active) panelPull.floatValue = reveal }
    LaunchedEffect(dismissals, active) {
        if (dismissed || !active) {
            lastDismissal = dismissals
            opening = false
            dragging = false
            pull = 0f
        }
    }
    AndroidView(
        factory = { WearWebViewViewport(it, webView).also { view -> viewport = view } },
        update = {
            it.update(
                scale,
                round,
                reset,
                active && !toolsOpen,
                haptic = { feedback -> haptic.performHapticFeedback(feedback) },
                onCornerLimit = {
                    feedbackCorner = it
                    cornerFeedback++
                },
                onStart = {
                    val held = progress * height
                    opening = false
                    dragging = true
                    held
                },
                onPull = { distance -> pull = distance },
                onEnd = { commit ->
                    dragging = false
                    opening = commit
                    pull = 0f
                },
            )
        },
        onRelease = { it.removeView(webView) },
        modifier = Modifier.fillMaxSize()
            .onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
            // The shared menu still slides and dims above this page. Scaling AndroidView here
            // changes Chromium's visual viewport even though the native layout stays fixed.
            .semantics {
                if (active && !toolsOpen) {
                    customActions = listOf(
                        CustomAccessibilityAction(toolsLabel) {
                            opening = true
                            true
                        },
                    )
                }
            }
            .onRotaryScrollEvent {
                if (toolsOpen || !active) return@onRotaryScrollEvent false
                viewport?.rotate(it.verticalScrollPixels)
                true
            }
            .requestFocusOnHierarchyActive().focusable(active && !toolsOpen),
    )
    val edgeColor = MaterialTheme.colorScheme.primary
    if (active && !toolsOpen && edgeAlpha.value > 0f) {
        Canvas(Modifier.fillMaxSize().testTag("web-corner-feedback")) {
            val inset = 3.dp.toPx()
            listOf(if (feedbackCorner.x > 0) 150f else -30f, if (feedbackCorner.y > 0) 240f else 60f).forEach { start ->
                drawArc(
                    edgeColor.copy(alpha = edgeAlpha.value),
                    start,
                    60f,
                    false,
                    Offset(inset, inset),
                    Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(3.dp.toPx()),
                )
            }
        }
    }
}

private const val WebPageBaseScale = 0.6f

internal class WearViewportWebView(context: Context) : WebView(context) {
    private val heightOverflow: Int get() = (parent as? WearWebViewViewport)?.let { height - it.height } ?: 0
    private val environment = object {
        @Volatile
        var snapshot = JSONObject().put("version", 1).put("scale", WebPageBaseScale.toDouble()).put("round", resources.configuration.isScreenRound)
            .put("hourCycle", if (DateFormat.is24HourFormat(context)) "h23" else "h12").toString()

        @JavascriptInterface
        fun getEnvironment(): String = snapshot

        @JavascriptInterface
        fun resetRotaryTarget() {
            post { (parent as? WearWebViewViewport)?.resetRotaryTarget() }
        }
    }

    init {
        addJavascriptInterface(environment, "wearWebUi")
    }

    fun updateEnvironment(scale: Float, round: Boolean) {
        val snapshot = JSONObject().put("version", 1).put("scale", scale.toDouble()).put("round", round)
            .put("hourCycle", if (DateFormat.is24HourFormat(context)) "h23" else "h12").toString()
        if (snapshot == environment.snapshot) return
        environment.snapshot = snapshot
        evaluateJavascript("window.dispatchEvent(new CustomEvent('wear-environment-change', {detail: $snapshot}));", null)
    }

    override fun getLocationInWindow(outLocation: IntArray) {
        super.getLocationInWindow(outLocation)
        // Chromium compares the unscaled bottom with the window to size visualViewport.
        // Account for the extra layout height already fitted inside the viewport by scaling.
        outLocation[1] -= heightOverflow
    }

    override fun getLocationOnScreen(outLocation: IntArray) {
        super.getLocationOnScreen(outLocation)
        // Android calls getLocationInWindow above. Restore the actual origin for accessibility.
        outLocation[1] += heightOverflow
    }
}

/** Fixed page dimensions per window and explicit zoom setting; gestures only translate the page. */
@SuppressLint("ViewConstructor")
internal class WearWebViewViewport(context: Context, private val webView: WebView) : ViewGroup(context) {
    private var pageScale = 1f
    private var round = false
    private var resetPosition = 0
    private var offsetX = 0f
    private var offsetY = 0f
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var panning = false
    private var corner = WebCorner.Default
    private var cornerTarget = WebCorner.Default
    private var cornerCandidate: WebCorner? = null
    private var cornerProgress = 0f
    private var restoring: ValueAnimator? = null
    private var hostCanceled = false
    private var pullingTools = false
    private var gestureDecided = false
    private var gesture = 0
    private var touching = false
    private var rotaryPull = 0f
    private var rotaryTime = 0L
    private var rotaryCommitted = false
    private var rotaryGeneration = 0
    private var rotaryUrl: String? = null
    private val rotaryEvents = ArrayDeque<RotaryEvent>()
    private class RotaryEvent(val pixels: Float, val generation: Int, var atTop: Boolean? = null) {
        var querying = false
    }
    private var hintObservation = 0
    private var atTop: Boolean? = null
    private var pull = 0f
    private var interactionEnabled = true
    private var haptic: (HapticFeedbackType) -> Unit = {}
    private var onStart: () -> Float = { 0f }
    private var onPull: (Float) -> Unit = {}
    private var onEnd: (Boolean) -> Unit = {}
    private var onCornerLimit: (WebCorner) -> Unit = {}
    private var cornerAtLimit = false
    private var rotaryTarget: Pair<Float, Float>? = null
    private var rotaryTargetUrl: String? = null
    private val configuration = ViewConfiguration.get(context)
    private val touchSlop = configuration.scaledTouchSlop
    private val pullThreshold = WearPullThreshold.value * resources.displayMetrics.density

    init {
        // WebView's native edge effect can stretch/shrink its drawing without changing any
        // CSS dimensions. The host owns boundary gestures, including after a corner reveal.
        webView.overScrollMode = OVER_SCROLL_NEVER
        webView.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = false
            // The tools menu owns visual zoom. Native pinch/double-tap zoom would change the
            // visual viewport independently and break the fixed page and touch mapping.
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
        }
        addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        webView.pivotX = 0f
        webView.pivotY = 0f
    }

    fun update(
        scale: Float,
        isRound: Boolean,
        reset: Int,
        enabled: Boolean,
        haptic: (HapticFeedbackType) -> Unit,
        onCornerLimit: (WebCorner) -> Unit,
        onStart: () -> Float,
        onPull: (Float) -> Unit,
        onEnd: (Boolean) -> Unit,
    ) {
        if (interactionEnabled && !enabled) {
            touching = false
            pullingTools = false
            resetRotaryTarget()
            finishCorner(false)
        }
        interactionEnabled = enabled
        this.haptic = haptic
        this.onCornerLimit = onCornerLimit
        this.onStart = onStart
        this.onPull = onPull
        this.onEnd = onEnd
        val scaleChanged = pageScale != scale
        if (scaleChanged || round != isRound || resetPosition != reset) {
            if (resetPosition != reset) {
                restoring?.cancel()
                restoring = null
                corner = WebCorner.Default
                offsetX = 0f
                offsetY = 0f
            }
            pageScale = scale
            round = isRound
            if (!round) corner = WebCorner.Default
            offsetX = corner.x * width / 4f
            offsetY = corner.y * height / 4f
            resetPosition = reset
            resetRotaryTarget()
        }
        webView.scaleX = scale
        webView.scaleY = scale
        (webView as? WearViewportWebView)?.updateEnvironment(scale, isRound)
        // Only an explicit menu zoom changes the responsive layout, never gesture progress.
        if (scaleChanged) requestLayout() else positionPage()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        webView.measure(
            MeasureSpec.makeMeasureSpec((width / pageScale).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((height / pageScale).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        webView.layout(0, 0, webView.measuredWidth, webView.measuredHeight)
        if (!panning && restoring == null) {
            offsetX = corner.x * width / 4f
            offsetY = corner.y * height / 4f
        }
        positionPage()
    }

    // Chromium uses native screen coordinates to derive visualViewport. Corner offsets must
    // affect only drawing and input, otherwise scrolling after a pan resizes fixed WebUI content.
    val pageTranslationX: Float get() = webView.translationX + offsetX
    val pageTranslationY: Float get() = webView.translationY + offsetY

    override fun drawChild(canvas: Canvas, child: android.view.View, drawingTime: Long): Boolean {
        val checkpoint = canvas.save()
        if (child === webView) canvas.translate(offsetX, offsetY)
        return try {
            super.drawChild(canvas, child, drawingTime)
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }

    override fun getChildVisibleRect(child: android.view.View, rect: Rect, offset: Point?): Boolean {
        if (child !== webView) return super.getChildVisibleRect(child, rect, offset)
        // Report the complete scaled child to Chromium. The corner position is a drawing
        // translation applied by this parent and must never become a smaller visual viewport.
        val bounds = RectF(rect)
        child.matrix.mapRect(bounds)
        bounds.offset(child.left.toFloat(), child.top.toFloat())
        bounds.roundOut(rect)
        offset?.let {
            val point = floatArrayOf(it.x.toFloat(), it.y.toFloat())
            child.matrix.mapPoints(point)
            it.set(point[0].toInt() + child.left, point[1].toInt() + child.top)
        }
        return !rect.isEmpty
    }
    private fun positionPage() {
        offsetX = if (round) offsetX.coerceIn(-width / 4f, width / 4f) else 0f
        offsetY = if (round) offsetY.coerceIn(-height / 4f, height / 4f) else 0f
        webView.translationX = (width - webView.width * pageScale) / 2f
        webView.translationY = (height - webView.height * pageScale) / 2f
        invalidate()
    }

    private fun pagePoint(x: Float, y: Float) = Pair(
        ((x - pageTranslationX) / pageScale / webView.width).coerceIn(0f, 1f),
        ((y - pageTranslationY) / pageScale / webView.height).coerceIn(0f, 1f),
    )

    /** Reads the hit element's complete scroll chain without changing the module's DOM or handlers. */
    private fun queryScroll(
        point: Pair<Float, Float>,
        onPageChanged: () -> Unit = {},
        result: (atTop: Boolean, scrollable: Boolean) -> Unit,
    ) {
        val requestGesture = gesture
        val url = webView.url
        if (!webView.settings.javaScriptEnabled) {
            result(!webView.canScrollVertically(-1), webView.canScrollVertically(-1) || webView.canScrollVertically(1))
            return
        }
        webView.evaluateJavascript(
            """(() => {
                const v = window.visualViewport;
                const x = ${point.first} * (v ? v.width : innerWidth) + (v ? v.offsetLeft : 0);
                const y = ${point.second} * (v ? v.height : innerHeight) + (v ? v.offsetTop : 0);
                let e = document.elementFromPoint(x, y), top = !v || v.offsetTop <= 1;
                let scrollable = !!v && v.height < innerHeight - 1;
                if (!e) return null;
                while (e) {
                    const s = getComputedStyle(e);
                    if (e === document.scrollingElement || /auto|scroll|overlay/.test(s.overflowY)) {
                        if (e.scrollHeight > e.clientHeight + 1) {
                            scrollable = true;
                            if (e.scrollTop > 1) top = false;
                        }
                    }
                    e = e.parentElement;
                }
                const root = document.scrollingElement;
                if (root && root.scrollTop > 1) top = false;
                return {top, scrollable};
            })()
            """.trimIndent(),
        ) { value ->
            if (requestGesture != gesture || !interactionEnabled || webView.parent !== this) return@evaluateJavascript
            if (webView.url != url) {
                onPageChanged()
                return@evaluateJavascript
            }
            val state = runCatching { JSONObject(value) }.getOrNull()
            result(state?.optBoolean("top") == true, state?.optBoolean("scrollable") == true)
        }
    }

    /** Poll the same nested scroll chain used by touch, without installing a JS bridge. */
    fun queryHintTop(result: (Boolean) -> Unit) {
        val observation = ++hintObservation
        if (!interactionEnabled || !isAttachedToWindow || webView.url == null || webView.width <= 0 || webView.height <= 0) {
            result(false)
            return
        }
        val point = rotaryTarget?.takeIf { rotaryTargetUrl == webView.url }
            ?: pagePoint(width / 2f, height / 2f)
        queryScroll(point) { top, _ ->
            if (observation == hintObservation && isAttachedToWindow) result(top)
        }
    }

    fun cancelHintObservation() {
        hintObservation++
    }

    private fun cancelRotary() {
        rotaryEvents.clear()
        rotaryGeneration++
        rotaryPull = 0f
        rotaryCommitted = false
    }

    fun resetRotaryTarget() {
        cancelRotary()
        rotaryUrl = webView.url
        rotaryTarget = null
        rotaryTargetUrl = null
        gesture++
    }

    fun rotate(pixels: Float) {
        if (!interactionEnabled || !isAttachedToWindow || touching || panning || pullingTools || restoring != null || webView.width <= 0 || webView.height <= 0) {
            cancelRotary()
            return
        }
        if (rotaryUrl != webView.url) resetRotaryTarget()
        if (rotaryCommitted) return
        if (pixels >= 0f) {
            rotaryPull = 0f
            rotaryGeneration++
            rotaryEvents.addLast(RotaryEvent(pixels, rotaryGeneration, atTop = false))
            drainRotaryEvents()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - rotaryTime > 180) {
            rotaryPull = 0f
            rotaryGeneration++
        }
        rotaryTime = now
        rotaryEvents.addLast(RotaryEvent(pixels, rotaryGeneration))
        drainRotaryEvents()
    }

    private fun drainRotaryEvents() {
        while (rotaryEvents.isNotEmpty()) {
            val event = rotaryEvents.first()
            if (event.atTop == null) {
                if (event.querying) return
                event.querying = true
                val point = rotaryTarget?.takeIf { rotaryTargetUrl == webView.url }
                    ?: pagePoint(width / 2f, height / 2f)
                // Query only after earlier native events, so their scrolling precedes this snapshot.
                queryScroll(point, onPageChanged = {
                    // Only this waiting event owns the queue; hint/touch queries never release it.
                    if (rotaryEvents.firstOrNull() === event) resetRotaryTarget()
                }) { top, _ ->
                    event.atTop = top
                    drainRotaryEvents()
                }
                return
            }
            rotaryEvents.removeFirst()
            // Body delivery survives menu-only cancellation and keeps the input order.
            if (event.atTop == false) {
                if (event.generation == rotaryGeneration) rotaryPull = 0f
                dispatchPageScroll(event.pixels)
                continue
            }
            if (event.generation != rotaryGeneration || rotaryCommitted) continue
            if (SystemClock.uptimeMillis() - rotaryTime > 180) {
                rotaryPull = 0f
                rotaryGeneration++
                continue
            }
            // Match the list menu's crown direction, three-touch threshold and burst timeout.
            rotaryPull -= event.pixels
            if (rotaryPull >= pullThreshold * 3) {
                rotaryCommitted = true
                rotaryPull = 0f
                haptic(HapticFeedbackType.Confirm)
                onEnd(true)
            }
        }
    }

    private fun dispatchPageScroll(pixels: Float) {
        val point = rotaryTarget?.takeIf { rotaryTargetUrl == webView.url }
            ?: pagePoint(width / 2f, height / 2f)
        val now = SystemClock.uptimeMillis()
        val coords = MotionEvent.PointerCoords().apply {
            x = point.first * webView.width
            y = point.second * webView.height
            setAxisValue(MotionEvent.AXIS_VSCROLL, -pixels / pageScale / configuration.scaledVerticalScrollFactor)
        }
        val props = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        try {
            webView.dispatchGenericMotionEvent(event)
        } finally {
            event.recycle()
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!interactionEnabled) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                cancelRotary()
                gesture++
                downX = event.x
                downY = event.y
                lastY = event.y
                // A new finger starts from the last committed position, even when the native
                // settle animation has not delivered its final frame yet.
                restoring?.cancel()
                restoring = null
                offsetX = corner.x * width / 4f
                offsetY = corner.y * height / 4f
                positionPage()
                panning = false
                cornerAtLimit = false
                pullingTools = false
                gestureDecided = false
                hostCanceled = false
                cornerCandidate = if (round) cornerCandidate(event.x, event.y) else null
                atTop = null
                onPull(0f)
                val point = pagePoint(event.x, event.y)
                queryScroll(point) { top, scrollable ->
                    if (!gestureDecided) atTop = top
                    // Tapping a fixed footer does not replace the last scrollable target.
                    if (scrollable) {
                        rotaryTarget = point
                        rotaryTargetUrl = webView.url
                    }
                }
                // Keep the platform/outer page's left-edge back gesture available. Interior
                // drags still belong to the webpage and its nested scrolling elements.
                parent.requestDisallowInterceptTouchEvent(event.x > configuration.scaledEdgeSlop)
            }

            MotionEvent.ACTION_MOVE -> {
                classify(event)
                // Only an explicitly recognized host gesture may cancel a child's interception veto.
                if (panning || pullingTools) {
                    super.requestDisallowInterceptTouchEvent(false)
                    moveHost(event)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                gestureDecided = true
                hostCanceled = true
                finishCorner(false)
                if (pullingTools) {
                    pull = 0f
                    onEnd(false)
                }
            }
        }
        val pageEvent = MotionEvent.obtain(event)
        val handled = try {
            pageEvent.offsetLocation(-offsetX, -offsetY)
            super.dispatchTouchEvent(pageEvent)
        } finally {
            pageEvent.recycle()
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            pullingTools = false
            gesture++
            parent.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    private fun classify(event: MotionEvent) {
        if (event.pointerCount != 1 || gestureDecided || event.actionMasked != MotionEvent.ACTION_MOVE) return
        val dx = event.x - downX
        val dy = event.y - downY
        if (hypot(dx, dy) <= touchSlop) return
        if (downX <= configuration.scaledEdgeSlop && dx > touchSlop && abs(dx) > abs(dy) * 1.5f) {
            gestureDecided = true
            parent.requestDisallowInterceptTouchEvent(false)
            return
        }
        val diagonal = abs(dx) > abs(dy) * 0.65f && abs(dy) > abs(dx) * 0.65f
        val candidate = cornerCandidate
        if (diagonal && candidate != null && dx * (candidate.x - corner.x) > 0f && dy * (candidate.y - corner.y) > 0f) {
            if (abs(dx) <= touchSlop * 2 || abs(dy) <= touchSlop * 2) return
            cornerTarget = candidate
            cornerProgress = 0f
            panning = true
        } else {
            pullingTools = dy > 0f && abs(dx) < abs(dy) * 0.5f && atTop == true
            if (pullingTools) pull = onStart()
        }
        gestureDecided = true
        // Unknown or non-top scroll chains stay with WebView for the rest of this gesture.
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = panning || pullingTools

    private fun moveHost(event: MotionEvent) {
        if (!hostCanceled && event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount == 1) {
            if (panning) {
                val targetX = (cornerTarget.x - corner.x) * width / 4f
                val targetY = (cornerTarget.y - corner.y) * height / 4f
                cornerProgress = (minOf((event.x - downX) / targetX, (event.y - downY) / targetY) * 0.6f).coerceIn(0f, 1f)
                if (cornerProgress == 1f && !cornerAtLimit) {
                    haptic(HapticFeedbackType.GestureThresholdActivate)
                    onCornerLimit(if (cornerTarget == WebCorner.Default) corner else cornerTarget)
                }
                cornerAtLimit = cornerProgress == 1f
                offsetX = corner.x * width / 4f + targetX * cornerProgress
                offsetY = corner.y * height / 4f + targetY * cornerProgress
                positionPage()
            } else if (pullingTools) {
                val before = pull
                pull = (pull + event.y - lastY).coerceAtLeast(0f)
                if (before < pullThreshold && pull >= pullThreshold) haptic(HapticFeedbackType.GestureThresholdActivate)
                onPull(pull)
            }
            lastY = event.y
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            val commit = event.actionMasked == MotionEvent.ACTION_UP && !hostCanceled
            if (pullingTools) onEnd(commit && pull >= pullThreshold)
            finishCorner(commit && cornerProgress >= 0.5f)
        }
        return true
    }

    private fun cornerCandidate(x: Float, y: Float): WebCorner? {
        val nx = x / width - 0.5f
        val ny = y / height - 0.5f
        val expansion = minOf(0.03f, configuration.scaledEdgeSlop.toFloat() / minOf(width, height).coerceAtLeast(1) / 2)
        val atCornerEdge = abs(nx) in (0.2f - expansion)..(0.43f + expansion) && abs(ny) in (0.2f - expansion)..(0.43f + expansion) && hypot(nx, ny) <= 0.5f
        if (corner == WebCorner.Default) {
            return if (atCornerEdge) WebCorner.entries.firstOrNull { it.x * nx < 0f && it.y * ny < 0f } else null
        }
        val atCenter = abs(nx) <= 0.23f && abs(ny) <= 0.23f
        val atOppositeEdge = atCornerEdge && nx * corner.x > 0f && ny * corner.y > 0f
        return if (atCenter || atOppositeEdge) WebCorner.Default else null
    }

    /** A release always settles on one of five positions; another corner requires returning first. */
    private fun finishCorner(commit: Boolean) {
        if (!panning) return
        panning = false
        if (commit) corner = cornerTarget
        resetRotaryTarget()
        val startX = offsetX
        val startY = offsetY
        restoring?.cancel()
        restoring = null
        if (startX == corner.x * width / 4f && startY == corner.y * height / 4f) return
        restoring = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 160
            addUpdateListener {
                val fraction = it.animatedValue as Float
                offsetX = startX + (corner.x * width / 4f - startX) * fraction
                offsetY = startY + (corner.y * height / 4f - startY) * fraction
                positionPage()
                if (fraction == 1f) {
                    restoring = null
                    if (commit && !cornerAtLimit) {
                        cornerAtLimit = true
                        haptic(HapticFeedbackType.GestureThresholdActivate)
                        onCornerLimit(if (cornerTarget == WebCorner.Default) corner else cornerTarget)
                    }
                }
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        touching = false
        pullingTools = false
        resetRotaryTarget()
        cancelHintObservation()
        restoring?.cancel()
        restoring = null
        super.onDetachedFromWindow()
    }
}

internal enum class WebCorner(val x: Int, val y: Int) {
    Default(0, 0),
    TopLeft(1, 1),
    TopRight(-1, 1),
    BottomLeft(1, -1),
    BottomRight(-1, -1),
}
