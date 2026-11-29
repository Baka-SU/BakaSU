package org.bakasu.bakasu.ui.util

import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.layout.LayoutCoordinates
import org.bakasu.bakasu.ui.activity.PermissionRequestInterface
import org.bakasu.bakasu.ui.overscroll.StretchOverscrollCompensationState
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
val LocalStretchOverscrollCompensationState =
    staticCompositionLocalOf<StretchOverscrollCompensationState?> { null }

val LocalPermissionRequestInterface = compositionLocalOf<PermissionRequestInterface> {
    error("CompositionLocal LocalPermissionRequestInterface not present")
}
