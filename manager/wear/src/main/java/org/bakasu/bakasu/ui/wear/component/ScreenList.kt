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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.unit.IntOffset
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
import org.bakasu.bakasu.wear.R as AppR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

val LocalListFocus = compositionLocalOf<FocusRequester?> { null }

val LocalPanelDismissals = compositionLocalOf { 0 }

val LocalPanelHosted = compositionLocalOf { false }

val LocalPanelPull = compositionLocalOf { mutableFloatStateOf(0f) }

@Composable
fun ScreenList(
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
    itemSpacing: Dp = 4.dp,
    topContentPadding: Dp = 0.dp,
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    timeText: (@Composable () -> Unit)? = null,
    pageTitle: String? = null,
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val subPageTitle = LocalSubPageTitle.current
    val hint = LocalHintState.current
    val hintPageActive = LocalHintPageActive.current
    val hintOwner = remember { Any() }
    val hintAmount = animatedHintAmount(hint?.visible == true && hintPageActive && !LocalPanelHosted.current)
    val titleContent: (@Composable () -> Unit)? = timeText ?: subPageTitle?.let { title -> { TimeText(title) } }
    val screenTimeText: (@Composable () -> Unit)? = titleContent?.let { title ->
        { Box(Modifier.offset { IntOffset(0, (7.dp * hintAmount.value).roundToPx()) }) { title() } }
    }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val flingBehavior = ScrollableDefaults.flingBehavior()
    val behavior = RotaryScrollableDefaults.behavior(listState, flingBehavior)
    val rotaryBehavior = remember(listState, flingBehavior, density, configuration) { behavior }
    val transformationSpec = rememberListTransformationSpec()
    val pullOffset = remember { mutableFloatStateOf(0f) }
    val pullProgress = remember { mutableFloatStateOf(0f) }
    val reduceMotion = LocalReduceMotion.current
    val screenActive = LocalScreenIsActive.current
    val panelHosted = LocalPanelHosted.current
    var viewportHeight by remember { mutableFloatStateOf(1f) }
    var openingPanel by remember { mutableStateOf(false) }
    var closingPanel by remember { mutableStateOf(false) }
    var draggingPanel by remember { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { 48.dp.toPx() }
    val closeDirection = if (closePanelOnPullDown) 1f else -1f
    val closeProgress by animateFloatAsState(
        if (closingPanel) 1f else (closeDirection * pullProgress.floatValue * threshold / viewportHeight).coerceIn(0f, 1f),
        animationSpec = if (reduceMotion || draggingPanel || (closeDirection * pullProgress.floatValue > 0f && !closingPanel)) snap() else tween(180),
        finishedListener = { if (closingPanel && it == 1f && screenActive) onClosePanel?.invoke() },
    )
    val panelDismissals = LocalPanelDismissals.current
    var lastDismissal by remember { mutableIntStateOf(panelDismissals) }
    val panelWasDismissed = lastDismissal != panelDismissals
    val panelProgress = panelReveal(
        pullPixels = pullProgress.floatValue * threshold,
        height = viewportHeight,
        opening = openingPanel,
        dragging = draggingPanel,
        hosted = panelHosted,
        dismissed = panelWasDismissed,
        active = screenActive,
        onOpen = { onOpenPanel?.invoke() },
    )
    val panelPull = LocalPanelPull.current
    val revealProgress = when {
        panelWasDismissed && !panelHosted -> 0f
        panelHosted && hasOperationsPanel -> panelPull.floatValue
        else -> panelProgress
    }.coerceAtLeast(0f)
    val pageRecess = revealProgress.coerceIn(0f, 1.2f)
    val pageScale = 1f - 0.12f * pageRecess.coerceIn(0f, 1.2f)
    val closingPull = 1f - closeProgress

    LaunchedEffect(panelDismissals) {
        if (panelWasDismissed) {
            lastDismissal = panelDismissals
            openingPanel = false
            pullOffset.floatValue = 0f
            pullProgress.floatValue = 0f
        }
    }

    SideEffect {
        if (hasOperationsPanel && screenActive && !panelHosted) {
            panelPull.floatValue = pageRecess.coerceIn(0f, 1f)
        } else if (onClosePanel != null && screenActive && panelHosted) {
            panelPull.floatValue = closingPull
        }
    }

    DisposableEffect(hint, hintOwner) { onDispose { hint?.clear(hintOwner) } }
    LaunchedEffect(closePanelRequested, screenActive) {
        if (closePanelRequested && screenActive && onClosePanel != null) {
            onPanelClosing?.invoke()
            closingPanel = true
        }
    }

    LaunchedEffect(screenActive, panelHosted) {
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
    val atTop = remember(listState, topTolerance) {
        derivedStateOf { listState.layoutInfo.totalItemsCount == 0 || listState.isAtListStart(topTolerance) }
    }.value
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
    )
    val currentPanelPull = { if (onClosePanel != null) closeDirection * closeProgress * viewportHeight else panelProgress * viewportHeight }
    val gestureModifier = Modifier.refreshGesture(
        listState,
        pullOffset,
        pullProgress,
        enabled = screenActive && (!panelHosted || onClosePanel != null) && !isBusy && !closingPanel && !closePanelRequested,
        closePanelOnPullDown = closePanelOnPullDown,
        onOpenPanel = onOpenPanel?.let { open ->
            {
                if (!hasOperationsPanel) {
                    open()
                } else {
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
            openingPanel = false
            closingPanel = false
            draggingPanel = true
        },
        onPullEnd = { draggingPanel = false },
    )
    val loadingDescription = stringResource(AppR.string.wear_loading)
    val hasFooterButton = !isLoading && onClosePanel == null && (onBack != null || onConfirm != null || backToTop)
    val footerEnabled = (onConfirm == null || confirmEnabled) &&
        (onClosePanel != null || onConfirm != null || !backToTop || listState.canScrollBackward)
    val footerIcon = when {
        onClosePanel != null -> Icons.Rounded.KeyboardArrowDown
        onConfirm != null -> confirmIcon
        backToTop -> Icons.Rounded.VerticalAlignTop
        else -> Icons.AutoMirrored.Rounded.ArrowBack
    }
    val footerDescription = stringResource(
        when {
            onClosePanel != null -> AppR.string.wear_close_panel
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
        val timeSpace = if (LocalTimeOptions.current.mode == "hidden") {
            0.dp
        } else {
            with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() } +
                if (LocalConfiguration.current.isScreenRound) 20.dp else 12.dp
        }
        val contentPadding = PaddingValues(
            start = scaffoldPadding.calculateStartPadding(layoutDirection),
            end = scaffoldPadding.calculateEndPadding(layoutDirection),
            top = maxOf(scaffoldPadding.calculateTopPadding(), timeSpace) + topContentPadding,
            bottom = maxOf(scaffoldPadding.calculateBottomPadding(), if (onClosePanel != null) 24.dp else 0.dp),
        )
        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.semantics { contentDescription = loadingDescription })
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
                CompositionLocalProvider(LocalListFocus provides listFocus) {
                    TransformingLazyColumn(
                        modifier = Modifier.fillMaxSize().clipToBounds().focusRequester(listFocus),
                        state = listState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(itemSpacing, Alignment.Top),
                        flingBehavior = ScrollableDefaults.flingBehavior(),
                        rotaryScrollableBehavior = rotaryBehavior,
                    ) {
                        if (pageTitle != null) {
                            item { PageHeader(transformationSpec, pageTitle) }
                        }
                        content(transformationSpec)
                        if (!configuration.isScreenRound && hasFooterButton) {
                            item {
                                PageFooterButton(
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
                    LoadingIndicator(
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
        if (configuration.isScreenRound && hasFooterButton) {
            ScreenScaffold(
                scrollState = listState,
                modifier = pageModifier,
                timeText = screenTimeText,
                scrollIndicator = { if (!LocalScrollCaptureInProgress.current) ScrollIndicator(listState) },
                edgeButton = {
                    EdgeButton(
                        enabled = footerEnabled,
                        colors = if (tonalFooter) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
                        onClick = onFooterClick,
                        modifier = Modifier.scrollable(
                            listState,
                            orientation = Orientation.Vertical,
                            reverseDirection = true,
                            overscrollEffect = rememberOverscrollEffect(),
                        ),
                    ) {
                        if (onConfirm != null && confirmLabel != null) {
                            AutoMarqueeText(confirmLabel)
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
                scrollIndicator = { if (!LocalScrollCaptureInProgress.current) ScrollIndicator(listState) },
            ) { listContent(it) }
        }
    }
}

@Composable
fun rememberListTransformationSpec(): TransformationSpec = if (LocalConfiguration.current.isScreenRound) {
    rememberTransformationSpec()
} else {
    rememberTransformationSpec(
        ResponsiveTransformationSpec.smallScreen(
            containerAlpha = TransformationVariableSpec(1f),
            contentAlpha = TransformationVariableSpec(1f),
            scale = TransformationVariableSpec(1f),
        ),
        ResponsiveTransformationSpec.largeScreen(
            containerAlpha = TransformationVariableSpec(1f),
            contentAlpha = TransformationVariableSpec(1f),
            scale = TransformationVariableSpec(1f),
        ),
    )
}
