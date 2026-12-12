package org.bakasu.bakasu.ui.wear.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.lazy.ResponsiveTransformationSpec
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.TransformationVariableSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

internal val LocalWearListFocus = compositionLocalOf<FocusRequester?> { null }

/** Signals that a menu has closed so its page can release the held reveal. */
val LocalWearPanelDismissals = compositionLocalOf { 0 }

/** Whether the shared operations host currently owns the reveal. */
val LocalWearPanelHosted = compositionLocalOf { false }

/** Panel reveal from 0 (closed) to 1 (open), shared with overlays such as the pager indicator. */
val LocalWearPanelPull = compositionLocalOf { mutableFloatStateOf(0f) }

/**
 * A Wear screen whose crown and vertical touch gestures scroll only its own content.
 *
 * The list uses the [ScreenScaffold] content padding (5.2% side and 10% vertical margins); items
 * raise the top and bottom padding with `minimumVerticalContentPadding` when they sit at an edge.
 */
@Composable
fun WearList(
    isLoading: Boolean = false,
    isRefreshing: Boolean = false,
    isBusy: Boolean = false,
    onBack: (() -> Unit)? = null,
    tonalFooter: Boolean = false,
    onConfirm: (() -> Unit)? = null,
    confirmLabel: String? = null,
    confirmIcon: ImageVector = Icons.Rounded.Check,
    confirmEnabled: Boolean = true,
    backToTop: Boolean = false,
    onOpenPanel: (() -> Unit)? = null,
    hasOperationsPanel: Boolean = false,
    onClosePanel: (() -> Unit)? = null,
    closePanelOnPullDown: Boolean = false,
    onPanelClosing: (() -> Unit)? = null,
    closePanelRequested: Boolean = false,
    panelLabel: String? = null,
    itemSpacing: Dp = WearItemSpacing,
    topContentPadding: Dp = 0.dp,
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    timeText: (@Composable () -> Unit)? = null,
    pageTitle: String? = null,
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val subPageTitle = LocalWearSubPageTitle.current
    val hint = LocalWearHintState.current
    val hintPageActive = LocalWearHintPageActive.current
    val hintOwner = remember { Any() }
    DisposableEffect(hint, hintOwner) { onDispose { hint?.clear(hintOwner) } }
    val hintAmount = animatedWearHintAmount(hint?.visible == true && hintPageActive && !LocalWearPanelHosted.current)
    val titleContent: (@Composable () -> Unit)? = timeText ?: subPageTitle?.let { title -> { WearTimeText(title) } }
    val screenTimeText: (@Composable () -> Unit)? = titleContent?.let { title -> { Box(Modifier.offset(y = WearOperationsHintSpace * hintAmount)) { title() } } }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val flingBehavior = ScrollableDefaults.flingBehavior()
    val behavior = RotaryScrollableDefaults.behavior(listState, flingBehavior)
    // In Wear Compose 1.7.1 the default factory creates a new scroll accumulator on every call.
    // Keep it across recompositions so a stream of crown events can finish its scroll animation.
    val rotaryBehavior = remember(listState, flingBehavior, density, configuration) { behavior }
    val transformationSpec = rememberWearTransformationSpec()
    val pullOffset = remember { mutableFloatStateOf(0f) }
    val pullProgress = remember { mutableFloatStateOf(0f) }
    val reduceMotion = LocalReduceMotion.current
    val screenActive = LocalScreenIsActive.current
    // The page yields gestures and reveal updates while the shared menu is active.
    val panelHosted = LocalWearPanelHosted.current
    var viewportHeight by remember { mutableFloatStateOf(1f) }
    var openingPanel by remember { mutableStateOf(false) }
    var closingPanel by remember { mutableStateOf(false) }
    var draggingPanel by remember { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { WearPullThreshold.toPx() }
    val closeDirection = if (closePanelOnPullDown) 1f else -1f
    val closeProgress by animateFloatAsState(
        if (closingPanel) 1f else (closeDirection * pullProgress.floatValue * threshold / viewportHeight).coerceIn(0f, 1f),
        animationSpec = if (reduceMotion || draggingPanel || (closeDirection * pullProgress.floatValue > 0f && !closingPanel)) snap() else tween(180),
        label = "wear-panel-close",
        finishedListener = { if (closingPanel && it == 1f && screenActive) onClosePanel?.invoke() },
    )
    LaunchedEffect(closePanelRequested, screenActive) {
        if (closePanelRequested && screenActive && onClosePanel != null) {
            onPanelClosing?.invoke()
            closingPanel = true
        }
    }
    val panelDismissals = LocalWearPanelDismissals.current
    var lastDismissal by remember { mutableIntStateOf(panelDismissals) }
    val panelWasDismissed = lastDismissal != panelDismissals
    val panelProgress = wearPanelReveal(
        pullPixels = pullProgress.floatValue * threshold,
        height = viewportHeight,
        opening = openingPanel,
        dragging = draggingPanel,
        hosted = panelHosted,
        dismissed = panelWasDismissed,
        active = screenActive,
        onOpen = { onOpenPanel?.invoke() },
    )
    // Movement, scale and scrim share the reveal, including the destination's closing animation.
    val panelPull = LocalWearPanelPull.current
    val revealProgress = when {
        panelWasDismissed && !panelHosted -> 0f
        panelHosted && hasOperationsPanel -> panelPull.floatValue
        else -> panelProgress
    }.coerceAtLeast(0f)
    val pageRecess = revealProgress.coerceIn(0f, WearPageRecessLimit)
    val pageScale = wearPanelPageScale(pageRecess)
    // Clear the preview so the closing panel reveals the page beneath it.
    LaunchedEffect(panelDismissals) {
        if (panelWasDismissed) {
            lastDismissal = panelDismissals
            openingPanel = false
            pullOffset.floatValue = 0f
            pullProgress.floatValue = 0f
        }
    }
    // The opening page publishes its reveal; the hosted menu publishes the reverse on closing.
    // Observe closing frames here, so they recompose and republish even after the finger lifts.
    val closingPull = 1f - closeProgress
    SideEffect {
        if (hasOperationsPanel && screenActive && !panelHosted) {
            panelPull.floatValue = pageRecess.coerceIn(0f, 1f)
        } else if (onClosePanel != null && screenActive && panelHosted) {
            panelPull.floatValue = closingPull
        }
    }
    // An inactive page retains its pull only while its menu is hosted.
    LaunchedEffect(screenActive, panelHosted) {
        // An outgoing menu must not complete a delayed Back against the newly opened page.
        if (!screenActive && onClosePanel != null) {
            closingPanel = false
            draggingPanel = false
            pullOffset.floatValue = 0f
            pullProgress.floatValue = 0f
        }
        if (!screenActive && !panelHosted) {
            openingPanel = false
            pullOffset.floatValue = 0f
            pullProgress.floatValue = 0f
        }
    }
    val topTolerance = with(density) { 2.dp.roundToPx() }
    val atTop = listState.layoutInfo.totalItemsCount == 0 || listState.isAtWearListStart(topTolerance)
    SideEffect {
        hint?.publish(
            hintOwner,
            available = onOpenPanel != null && hasOperationsPanel && onClosePanel == null,
            atTop = atTop,
            busy = isBusy || closingPanel || closePanelRequested,
            active = hintPageActive && screenActive && !panelHosted,
            title = subPageTitle ?: pageTitle,
        )
    }
    val animatedOffset by animateFloatAsState(
        pullOffset.floatValue,
        animationSpec = if (reduceMotion || pullOffset.floatValue != 0f) snap() else tween(180),
        label = "wear-boundary-pull",
    )
    val currentPanelPull = { if (onClosePanel != null) closeDirection * closeProgress * viewportHeight else panelProgress * viewportHeight }
    // Keep the gesture on the stationary viewport while its pages move underneath it.
    val gestureModifier = Modifier.wearRefreshGesture(
        listState,
        pullOffset,
        pullProgress,
        // Once closing is committed, another touch or crown event must not cancel its callback.
        enabled = screenActive && (!panelHosted || onClosePanel != null) && !isBusy && !closingPanel && !closePanelRequested,
        closePanelOnPullDown = closePanelOnPullDown,
        onOpenPanel = onOpenPanel?.let { open ->
            {
                if (!hasOperationsPanel) {
                    open()
                } else {
                    // The preview finishes the reveal itself, then hands the panel to its destination.
                    openingPanel = true
                }
            }
        },
        onClosePanel = if (onClosePanel != null) {
            {
                onPanelClosing?.invoke()
                closingPanel = true
            }
        } else {
            null
        },
        panelLabel = panelLabel,
        currentPanelPull = currentPanelPull,
        onPullStart = {
            val currentPull = currentPanelPull()
            openingPanel = false
            closingPanel = false
            draggingPanel = true
            currentPull
        },
        onPullEnd = { draggingPanel = false },
    )
    val loadingDescription = stringResource(WearR.string.wear_loading)
    val hasFooterButton = !isLoading && onClosePanel == null && (onBack != null || onConfirm != null || backToTop)
    val footerEnabled = (onConfirm == null || confirmEnabled) &&
        (onClosePanel != null || onConfirm != null || !backToTop || listState.canScrollBackward)
    val footerIcon = when {
        onClosePanel != null -> Icons.Rounded.KeyboardArrowDown
        onConfirm != null -> confirmIcon
        backToTop -> Icons.Rounded.VerticalAlignTop
        else -> Icons.Rounded.ArrowBack
    }
    val footerDescription = stringResource(
        when {
            onClosePanel != null -> WearR.string.wear_close_panel
            onConfirm != null -> R.string.confirm
            backToTop -> R.string.scroll_to_top
            else -> R.string.back
        },
    )
    val onFooterClick: () -> Unit = {
        if (onClosePanel != null) {
            onPanelClosing?.invoke()
            onClosePanel()
        } else if (onConfirm != null) {
            onConfirm()
        } else if (backToTop) {
            scope.launch { if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0) }
        } else {
            onBack?.invoke()
        }
    }
    val listContent: @Composable (PaddingValues) -> Unit = { scaffoldPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val timeSpace = if (LocalWearTimeOptions.current.mode == "hidden") {
            0.dp
        } else {
            with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() } +
                if (LocalConfiguration.current.isScreenRound) 20.dp else 12.dp
        }
        val contentPadding = PaddingValues(
            start = scaffoldPadding.calculateStartPadding(layoutDirection),
            end = scaffoldPadding.calculateEndPadding(layoutDirection),
            top = maxOf(scaffoldPadding.calculateTopPadding(), timeSpace) + topContentPadding,
            // Keep the final menu button inside the bottom edge, including on round screens.
            bottom = maxOf(scaffoldPadding.calculateBottomPadding(), if (onClosePanel != null) 24.dp else 0.dp),
        )
        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                WearLoadingIndicator(Modifier.semantics { contentDescription = loadingDescription })
            }
        } else {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationY = if (panelHosted && onClosePanel != null) {
                        0f
                    } else if (!hasOperationsPanel || pullProgress.floatValue < 0f) {
                        animatedOffset
                    } else {
                        0f
                    }
                },
            ) {
                val listFocus = remember { FocusRequester() }
                CompositionLocalProvider(LocalWearListFocus provides listFocus) {
                    TransformingLazyColumn(
                        modifier = Modifier.fillMaxSize().clipToBounds().focusRequester(listFocus),
                        state = listState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(itemSpacing, Alignment.Top),
                        flingBehavior = ScrollableDefaults.flingBehavior(),
                        rotaryScrollableBehavior = rotaryBehavior,
                    ) {
                        if (pageTitle != null) {
                            item { WearPageHeader(transformationSpec, pageTitle) }
                        }
                        content(transformationSpec)
                        if (!configuration.isScreenRound && hasFooterButton) {
                            item {
                                WearPageFooterButton(
                                    onClick = onFooterClick,
                                    enabled = footerEnabled,
                                    tonal = tonalFooter,
                                    icon = footerIcon,
                                    contentDescription = if (onConfirm != null) confirmLabel ?: footerDescription else footerDescription,
                                    label = confirmLabel.takeIf { onConfirm != null },
                                )
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = contentPadding.calculateTopPadding()),
                    enter = slideInVertically(
                        animationSpec = if (reduceMotion) snap() else tween(180),
                        initialOffsetY = { with(density) { -16.dp.roundToPx() } },
                    ) + fadeIn(animationSpec = if (reduceMotion) snap() else tween(180)) +
                        scaleIn(animationSpec = if (reduceMotion) snap() else tween(180), initialScale = 0.9f),
                    exit = slideOutVertically(
                        animationSpec = if (reduceMotion) snap() else tween(180),
                        targetOffsetY = { with(density) { -16.dp.roundToPx() } },
                    ) + fadeOut(animationSpec = if (reduceMotion) snap() else tween(180)) +
                        scaleOut(animationSpec = if (reduceMotion) snap() else tween(180), targetScale = 0.9f),
                ) {
                    WearLoadingIndicator(
                        Modifier.semantics { contentDescription = loadingDescription },
                        contained = true,
                    )
                }
            }
        }
    }
    val pageModifier = Modifier.graphicsLayer {
        translationY = if (onClosePanel != null) closeDirection * closeProgress * viewportHeight else 0f
        if (hasOperationsPanel) {
            scaleX = pageScale
            scaleY = pageScale
        }
    }
    Box(
        Modifier.fillMaxSize().then(gestureModifier).onSizeChanged { viewportHeight = it.height.toFloat().coerceAtLeast(1f) },
    ) {
        // Keep this scaffold and its list alive throughout refresh to preserve item
        // transformation nodes and their scroll progress; only the indicator changes.
        if (configuration.isScreenRound && hasFooterButton) {
            ScreenScaffold(
                scrollState = listState,
                modifier = pageModifier,
                timeText = screenTimeText,
                scrollIndicator = { if (!LocalScrollCaptureInProgress.current) WearScrollIndicator(listState) },
                edgeButton = {
                    EdgeButton(
                        enabled = footerEnabled,
                        colors = if (tonalFooter) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
                        onClick = onFooterClick,
                        // Let drags on the edge button scroll the list.
                        modifier = Modifier.scrollable(
                            listState,
                            orientation = Orientation.Vertical,
                            reverseDirection = true,
                            overscrollEffect = rememberOverscrollEffect(),
                        ),
                    ) {
                        if (onConfirm != null && confirmLabel != null) {
                            WearAutoMarqueeText(confirmLabel)
                        } else {
                            Icon(footerIcon, contentDescription = footerDescription)
                        }
                    }
                },
            ) { listContent(it) }
        } else {
            ScreenScaffold(
                scrollState = listState,
                modifier = pageModifier,
                timeText = screenTimeText,
                scrollIndicator = { if (!LocalScrollCaptureInProgress.current) WearScrollIndicator(listState) },
            ) { listContent(it) }
        }
    }
}

/** Dimming follows the complete reveal, so the page remains visible while it recedes. */
internal const val WearPanelDimReach = 1f

internal const val WearPanelMaxDim = 1f

/** A bound on the page overshoot, so a long pull cannot shrink it far out of shape. */
private const val WearPageRecessLimit = 1.2f

val WearItemSpacing = 4.dp

val WearCompactItemSpacing = 2.dp

@Composable
internal fun rememberWearTransformationSpec(): TransformationSpec = if (LocalConfiguration.current.isScreenRound) {
    rememberTransformationSpec()
} else {
    rememberTransformationSpec(SquareSmallScreenSpec, SquareLargeScreenSpec)
}

private val SquareItemSpec = TransformationVariableSpec(1f)
private val SquareSmallScreenSpec = ResponsiveTransformationSpec.smallScreen(containerAlpha = SquareItemSpec, contentAlpha = SquareItemSpec, scale = SquareItemSpec)
private val SquareLargeScreenSpec = ResponsiveTransformationSpec.largeScreen(containerAlpha = SquareItemSpec, contentAlpha = SquareItemSpec, scale = SquareItemSpec)
