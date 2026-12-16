package org.bakasu.bakasu.ui.wear.component

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedModifier
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.angularSize
import androidx.wear.compose.foundation.background
import androidx.wear.compose.foundation.curvedBox
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.radialSize
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import kotlin.math.abs
import kotlin.math.hypot
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.wear.R
import org.json.JSONObject

@Composable
internal fun PageWebView(
    webView: WebView,
    onExit: () -> Unit,
    onBackChanged: ((() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pageLoaded: Boolean = false,
    pageLoadVersion: Int = 0,
) {
    val round = LocalConfiguration.current.isScreenRound
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val screenActive = enabled && LocalScreenIsActive.current && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var scaleIndex by remember(webView) { mutableIntStateOf(0) }
    var textPercent by remember(webView) { mutableIntStateOf(webView.settings.textZoom) }
    var resetPosition by remember(webView) { mutableIntStateOf(0) }
    var toolsOpen by remember(webView) { mutableStateOf(false) }
    val scaleEnabled = (webView as? ViewportWebView)?.pageScaleEnabled ?: true
    val scale = if (scaleEnabled) listOf(0.6f, 0.8f, 1f)[scaleIndex] else 1f
    val scalePercent = listOf(100, 133, 167)[scaleIndex]
    SideEffect {
        webView.settings.textZoom = textPercent
        (webView as? ViewportWebView)?.updateEnvironment(scale, round)
    }
    val toolsLabel = stringResource(R.string.wear_web_tools)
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
    OperationsBackHandler(screenActive, blockRightSwipe = toolsOpen) { currentBack() }
    ScreenScaffold(
        modifier = modifier.imePadding(),
        contentPadding = PaddingValues(0.dp),
        timeText = {},
        overscrollEffect = null,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).clipToBounds()) {
            OperationsHost(
                menuKey = "web-tools",
                showHint = true,
                menuOpen = toolsOpen,
                menuActive = toolsOpen && screenActive,
                hintActive = screenActive,
                menuContent = { onClosing ->
                    val actions = listOfNotNull(
                        R.string.wear_web_reset to IconAction(Icons.Rounded.CenterFocusStrong, stringResource(R.string.wear_web_reset), {
                            resetPosition++
                            scaleIndex = 0
                            toolsOpen = false
                        }),
                        if (scaleEnabled) {
                            R.string.wear_web_scale to IconAction(Icons.Rounded.ZoomIn, stringResource(R.string.wear_web_scale, scalePercent), {
                                scaleIndex = (scaleIndex + 1) % 3
                            })
                        } else {
                            null
                        },
                        R.string.wear_web_text_scale to IconAction(Icons.Rounded.TextFields, stringResource(R.string.wear_web_text_scale, textPercent), {
                            textPercent = if (textPercent >= 150) 100 else textPercent + 25
                        }),
                    )
                    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = actions.size)
                    ScreenList(onClosePanel = { toolsOpen = false }, onPanelClosing = onClosing, listState = listState) { spec ->
                        item { PageHeader(spec, toolsLabel) }
                        lazySegmentedColumn(actions, { it.first }) { (_, action) ->
                            SettingsJumpPageWidget(spec, action.label, action.onClick, icon = action.icon)
                        }
                    }
                },
            ) {
                key(webView) {
                    WebViewContent(webView, scale, round, resetPosition, screenActive, toolsOpen, toolsLabel, pageLoaded, pageLoadVersion) { toolsOpen = true }
                }
            }
        }
    }
}

@Composable
private fun WebViewContent(
    webView: WebView,
    scale: Float,
    round: Boolean,
    reset: Int,
    active: Boolean,
    toolsOpen: Boolean,
    toolsLabel: String,
    pageLoaded: Boolean,
    pageLoadVersion: Int,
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
    var viewport by remember(webView) { mutableStateOf<WebViewViewport?>(null) }
    val hint = LocalHintState.current
    val modulePage = webView.url?.startsWith("https://mui.kernelsu.org/") == true
    var innerAtTop by remember(webView, active, pageLoadVersion) { mutableStateOf(!pageLoaded || !modulePage) }
    if (active && pageLoaded && modulePage) {
        LifecycleResumeEffect(webView, pageLoadVersion) {
            val origin = webView.url?.takeIf { it.startsWith("https://mui.kernelsu.org/") }?.let { "https://mui.kernelsu.org" }
            innerAtTop = origin == null
            val observer = origin?.let { WebViewScrollObserver(webView, it) { top -> innerAtTop = top } }
            onPauseOrDispose { observer?.close() }
        }
    }
    var nativeAtTop by remember(webView, active, pageLoadVersion) { mutableStateOf(!webView.canScrollVertically(-1)) }
    DisposableEffect(webView, hint, active, pageLoadVersion) {
        webView.setOnScrollChangeListener { _, _, _, _, _ -> nativeAtTop = !webView.canScrollVertically(-1) }
        onDispose {
            webView.setOnScrollChangeListener(null)
            hint?.clear(webView)
        }
    }
    val atTop = nativeAtTop && innerAtTop
    val canOpenTools = active && (!pageLoaded || !modulePage || atTop)
    SideEffect {
        hint?.publish(webView, available = true, atTop = atTop, busy = false, active = active && !toolsOpen, title = null)
    }
    var height by remember { mutableFloatStateOf(1f) }
    var pull by remember { mutableFloatStateOf(0f) }
    var opening by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val dismissals = LocalPanelDismissals.current
    var lastDismissal by remember { mutableIntStateOf(dismissals) }
    val dismissed = lastDismissal != dismissals
    val panelPull = LocalPanelPull.current
    val progress = panelReveal(pull, height, opening, dragging, toolsOpen, dismissed, canOpenTools, onOpen)
    val reveal = if (toolsOpen) {
        panelPull.floatValue
    } else if (dismissed) {
        0f
    } else {
        progress
    }
    SideEffect { if (!toolsOpen && active) panelPull.floatValue = reveal }
    LaunchedEffect(dismissals, canOpenTools) {
        if (dismissed || !canOpenTools) {
            lastDismissal = dismissals
            opening = false
            dragging = false
            pull = 0f
        }
    }
    AndroidView(
        factory = { WebViewViewport(it, webView).also { view -> viewport = view } },
        update = {
            if (webView.scaleX != scale) {
                webView.scaleX = scale
                webView.scaleY = scale
                it.resetRotaryTarget()
                it.requestLayout()
            }
            it.update(
                round,
                reset,
                active && !toolsOpen,
                isAtTop = { innerAtTop && !webView.canScrollVertically(-1) },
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
            .semantics {
                if (canOpenTools && !toolsOpen) {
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
        val color = edgeColor.copy(alpha = edgeAlpha.value)
        val horizontal = if (feedbackCorner.x > 0) 180f else 0f
        val vertical = if (feedbackCorner.y > 0) 270f else 90f
        listOf(horizontal, vertical).forEach { angle ->
            CurvedLayout(Modifier.fillMaxSize().padding(1.5.dp), anchor = angle) {
                curvedBox(CurvedModifier.background(color).radialSize(3.dp).angularSize(60f)) {}
            }
        }
    }
}

class ViewportWebView(context: Context) : WebView(context) {
    var pageScaleEnabled by mutableStateOf(true)
        private set

    private val heightOverflow: Int get() = (parent as? WebViewViewport)?.let { height - it.height } ?: 0
    private val environment = object {
        @Volatile
        var snapshot = JSONObject().put("version", 1).put("scale", 0.6f.toDouble()).put("round", resources.configuration.isScreenRound)
            .put("hourCycle", if (DateFormat.is24HourFormat(context)) "h23" else "h12").toString()

        @JavascriptInterface
        fun getWearOSEnvironmentInfo(): String = snapshot

        @JavascriptInterface
        fun setScaleForWebViewEnable(enabled: Boolean) {
            post { pageScaleEnabled = enabled }
        }

        @JavascriptInterface
        fun resetRotaryTarget() {
            post { (parent as? WebViewViewport)?.resetRotaryTarget() }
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
        outLocation[1] -= heightOverflow
    }

    override fun getLocationOnScreen(outLocation: IntArray) {
        super.getLocationOnScreen(outLocation)
        outLocation[1] += heightOverflow
    }
}

@SuppressLint("ViewConstructor")
private class WebViewViewport(context: Context, private val webView: WebView) : ViewGroup(context) {
    private enum class Touch { Idle, Pending, Page, Corner, Tools }

    private val configuration = ViewConfiguration.get(context)
    private val touchSlop = configuration.scaledTouchSlop
    private val pullThreshold = 48.dp.value * resources.displayMetrics.density
    private var round = false
    private var resetPosition = 0
    private var pageOffset = Offset.Zero
        set(value) {
            field = if (round) value else Offset.Zero
            applyChildTranslation()
        }
    private val WebCorner.position get() = Offset(x * width / 4f, y * height / 4f)
    private var corner = WebCorner.Default
    private var cornerTarget = WebCorner.Default
    private var cornerProgress = 0f
    private var restoring: ValueAnimator? = null

    private var touch = Touch.Idle
    private var down = Offset.Zero
    private var lastY = 0f
    private var isAtTop: () -> Boolean = { false }
    private var startedAtTop = false
    private var pull = 0f

    private var rotaryPull = 0f
    private var rotaryTime = 0L
    private var rotaryCommitted = false
    private var rotaryUrl: String? = null
    private var rotaryTarget: Offset? = null

    private var interactionEnabled = true
    private var haptic: (HapticFeedbackType) -> Unit = {}
    private var onStart: () -> Float = { 0f }
    private var onPull: (Float) -> Unit = {}
    private var onEnd: (Boolean) -> Unit = {}
    private var onCornerLimit: (WebCorner) -> Unit = {}

    init {
        webView.overScrollMode = OVER_SCROLL_NEVER
        webView.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
        }
        addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        webView.pivotX = 0f
        webView.pivotY = 0f
    }

    fun update(
        isRound: Boolean,
        reset: Int,
        enabled: Boolean,
        isAtTop: () -> Boolean,
        haptic: (HapticFeedbackType) -> Unit,
        onCornerLimit: (WebCorner) -> Unit,
        onStart: () -> Float,
        onPull: (Float) -> Unit,
        onEnd: (Boolean) -> Unit,
    ) {
        if (interactionEnabled && !enabled) {
            finishCorner(false)
            touch = Touch.Idle
            resetRotaryTarget()
        }
        if (!isAtTop()) {
            startedAtTop = false
            rotaryPull = 0f
            rotaryCommitted = false
            if (touch == Touch.Tools) touch = Touch.Page
        }
        this.isAtTop = isAtTop
        interactionEnabled = enabled
        this.haptic = haptic
        this.onCornerLimit = onCornerLimit
        this.onStart = onStart
        this.onPull = onPull
        this.onEnd = onEnd
        if (round == isRound && resetPosition == reset) return
        if (resetPosition != reset || !isRound) corner = WebCorner.Default
        round = isRound
        resetPosition = reset
        snapToCorner()
        resetRotaryTarget()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        webView.measure(
            MeasureSpec.makeMeasureSpec((width / webView.scaleX).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((height / webView.scaleY).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        webView.layout(0, 0, webView.measuredWidth, webView.measuredHeight)
        applyChildTranslation()
        if (touch != Touch.Corner && restoring == null) pageOffset = corner.position
    }

    private fun applyChildTranslation() {
        webView.translationX = (width - webView.width * webView.scaleX) / 2f + pageOffset.x
        webView.translationY = (height - webView.height * webView.scaleY) / 2f + pageOffset.y
    }

    override fun getChildVisibleRect(child: android.view.View, rect: Rect, offset: Point?): Boolean {
        if (child !== webView) return super.getChildVisibleRect(child, rect, offset)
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

    private fun snapToCorner() {
        restoring?.cancel()
        restoring = null
        pageOffset = corner.position
    }

    private fun pagePoint(point: Offset): Offset {
        val local = point - Offset(webView.translationX, webView.translationY)
        return Offset(
            (local.x / webView.scaleX / webView.width).coerceIn(0f, 1f),
            (local.y / webView.scaleY / webView.height).coerceIn(0f, 1f),
        )
    }

    fun resetRotaryTarget() {
        rotaryUrl = webView.url
        rotaryTarget = null
        rotaryPull = 0f
        rotaryCommitted = false
    }

    fun rotate(pixels: Float) {
        if (!interactionEnabled || !isAttachedToWindow || touch != Touch.Idle || restoring != null) return
        if (webView.width == 0 || webView.height == 0) return
        if (rotaryUrl != webView.url) resetRotaryTarget()
        if (rotaryCommitted) return
        val now = SystemClock.uptimeMillis()
        if (pixels < 0f && isAtTop()) {
            if (now - rotaryTime > 180) rotaryPull = 0f
            rotaryTime = now
            rotaryPull -= pixels
            if (rotaryPull < pullThreshold * 3) return
            rotaryCommitted = true
            haptic(HapticFeedbackType.Confirm)
            onEnd(true)
            return
        }

        rotaryPull = 0f
        val point = rotaryTarget ?: pagePoint(Offset(width / 2f, height / 2f))
        val coords = MotionEvent.PointerCoords().apply {
            x = point.x * webView.width
            y = point.y * webView.height
            setAxisValue(MotionEvent.AXIS_VSCROLL, -pixels / webView.scaleY / configuration.scaledVerticalScrollFactor)
        }
        val props = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
        val scroll = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        try {
            webView.dispatchGenericMotionEvent(scroll)
        } finally {
            scroll.recycle()
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!interactionEnabled) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> beginTouch(event)

            MotionEvent.ACTION_MOVE -> moveTouch(event)

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (touch == Touch.Tools) onEnd(false)
                finishCorner(false)
                touch = Touch.Page
            }
        }
        val pageEvent = MotionEvent.obtain(event)
        val handled = try {
            super.dispatchTouchEvent(pageEvent)
        } finally {
            pageEvent.recycle()
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touch = Touch.Idle
            parent.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    private fun beginTouch(event: MotionEvent) {
        snapToCorner()
        touch = Touch.Pending
        down = Offset(event.x, event.y)
        lastY = event.y
        startedAtTop = isAtTop()
        onPull(0f)
        resetRotaryTarget()
        rotaryTarget = pagePoint(down)
        parent.requestDisallowInterceptTouchEvent(down.x > configuration.scaledEdgeSlop)
    }

    private fun moveTouch(event: MotionEvent) {
        if (event.pointerCount != 1) return
        val delta = Offset(event.x, event.y) - down
        if (touch == Touch.Pending) touch = classify(delta)
        if (touch != Touch.Corner && touch != Touch.Tools) return
        super.requestDisallowInterceptTouchEvent(false)
        if (touch == Touch.Corner) {
            val travel = cornerTarget.position - corner.position
            val progress = (minOf(delta.x / travel.x, delta.y / travel.y) * 0.6f).coerceIn(0f, 1f)
            if (progress == 1f && cornerProgress < 1f) notifyCornerLimit(corner, cornerTarget)
            cornerProgress = progress
            pageOffset = lerp(corner.position, cornerTarget.position, progress)
        } else {
            val before = pull
            pull = (pull + event.y - lastY).coerceAtLeast(0f)
            if (before < pullThreshold && pull >= pullThreshold) haptic(HapticFeedbackType.GestureThresholdActivate)
            onPull(pull)
        }
        lastY = event.y
    }

    private fun classify(delta: Offset): Touch {
        if (delta.getDistance() <= touchSlop) return Touch.Pending
        val dx = abs(delta.x)
        val dy = abs(delta.y)
        if (down.x <= configuration.scaledEdgeSlop && delta.x > touchSlop && dx > dy * 1.5f) {
            parent.requestDisallowInterceptTouchEvent(false)
            return Touch.Page
        }
        if (startedAtTop && isAtTop() && delta.y > 0f && dx < dy * 0.5f) {
            pull = onStart()
            return Touch.Tools
        }

        if (!round || minOf(dx, dy) <= maxOf(dx, dy) * 0.65f) return Touch.Page
        val nx = down.x / width - 0.5f
        val ny = down.y / height - 0.5f
        val expansion = minOf(0.03f, configuration.scaledEdgeSlop.toFloat() / minOf(width, height).coerceAtLeast(1) / 2)
        val edge = (0.2f - expansion)..(0.43f + expansion)
        val atCornerEdge = abs(nx) in edge && abs(ny) in edge && hypot(nx, ny) <= 0.5f
        val candidate = when {
            corner == WebCorner.Default && !atCornerEdge -> return Touch.Page
            corner == WebCorner.Default -> WebCorner.entries.firstOrNull { it.x * nx < 0f && it.y * ny < 0f } ?: return Touch.Page
            maxOf(abs(nx), abs(ny)) <= 0.23f -> WebCorner.Default
            atCornerEdge && nx * corner.x > 0f && ny * corner.y > 0f -> WebCorner.Default
            else -> return Touch.Page
        }
        val travel = candidate.position - corner.position
        if (delta.x * travel.x <= 0f || delta.y * travel.y <= 0f) return Touch.Page
        if (minOf(dx, dy) <= touchSlop * 2) return Touch.Pending
        cornerTarget = candidate
        cornerProgress = 0f
        return Touch.Corner
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = touch == Touch.Corner || touch == Touch.Tools

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val released = event.actionMasked == MotionEvent.ACTION_UP
        if (released || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (touch == Touch.Tools) onEnd(released && isAtTop() && pull >= pullThreshold)
            finishCorner(released && cornerProgress >= 0.5f)
        }
        return true
    }

    private fun notifyCornerLimit(from: WebCorner, to: WebCorner) {
        haptic(HapticFeedbackType.GestureThresholdActivate)
        onCornerLimit(if (to == WebCorner.Default) from else to)
    }

    private fun finishCorner(commit: Boolean) {
        if (touch != Touch.Corner) return
        val from = corner
        if (commit) corner = cornerTarget
        resetRotaryTarget()
        val start = pageOffset
        if (start == corner.position) return
        restoring = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 160
            addUpdateListener {
                val fraction = it.animatedFraction
                pageOffset = lerp(start, corner.position, fraction)
                if (fraction < 1f) return@addUpdateListener
                restoring = null
                if (commit && cornerProgress < 1f) notifyCornerLimit(from, corner)
            }
        }
        restoring?.start()
    }

    override fun onDetachedFromWindow() {
        touch = Touch.Idle
        resetRotaryTarget()
        snapToCorner()
        super.onDetachedFromWindow()
    }
}

private enum class WebCorner(val x: Int, val y: Int) {
    Default(0, 0),
    TopLeft(1, 1),
    TopRight(-1, 1),
    BottomLeft(1, -1),
    BottomRight(-1, -1),
}
