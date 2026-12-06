package org.bakasu.bakasu.ui.util

import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.layout.LayoutCoordinates
import org.bakasu.bakasu.ui.activity.PermissionRequestInterface
import org.bakasu.bakasu.ui.overscroll.StretchOverscrollCompensationScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop

val LocalSnackbarHost = compositionLocalOf<SnackbarHostState> {
    error("CompositionLocal LocalSnackbarController not present")
}

// Defaults to null so surfaces outside NavContainer (the crop activity, previews) simply skip blur.
val LocalBlurState = compositionLocalOf<LayerBackdrop?> { null }

val LocalPagerState = compositionLocalOf<PagerState> { error("No pager state") }
val LocalPortraitState = compositionLocalOf<Boolean> { error("No portrait state") }
val LocalPagerPage = staticCompositionLocalOf<Int?> { null }

val LocalHandlePageChange = compositionLocalOf<(Int) -> Unit> { error("No handle page change") }
val LocalSelectedPage = compositionLocalOf<Int> { error("No selected page") }

val LocalBackgroundBlurAnchor = staticCompositionLocalOf<LayoutCoordinates?> { null }
val LocalBackgroundBlurProvided = compositionLocalOf { false }
internal val LocalStretchOverscrollCompensationScope =
    staticCompositionLocalOf<StretchOverscrollCompensationScope?> { null }

val LocalPermissionRequestInterface = compositionLocalOf<PermissionRequestInterface> {
    error("CompositionLocal LocalPermissionRequestInterface not present")
}

val LocalTopBarHeightState = staticCompositionLocalOf<MutableIntState?> { null }
val LocalNavigationRailPresentState = staticCompositionLocalOf<MutableState<Boolean>?> { null }
