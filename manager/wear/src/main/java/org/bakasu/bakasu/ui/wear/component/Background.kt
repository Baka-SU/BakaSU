package org.bakasu.bakasu.ui.wear.component

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwipeToDismissBox as MaterialSwipeToDismissBox
import org.bakasu.bakasu.ui.wear.ManagerTheme

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun Background(content: @Composable BoxScope.() -> Unit) {
    val transition = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
        ?.transitionState?.collectAsStateWithLifecycle()?.value
    val back = (transition as? NavigationEventTransitionState.InProgress)
        ?.takeIf { it.direction == NavigationEventTransitionState.TRANSITIONING_BACK }
    val baseColor = MaterialTheme.colorScheme.background
    val backgroundAlpha by animateFloatAsState(
        targetValue = (1f - (back?.latestEvent?.progress ?: 0f)).coerceIn(0f, 1f),
        animationSpec = if (back != null) snap() else MaterialTheme.motionScheme.defaultEffectsSpec<Float>(),
    )
    Box(Modifier.fillMaxSize().drawBehind { drawRect(baseColor.copy(alpha = backgroundAlpha)) }) {
        content()
    }
}

@Composable
fun SwipeToDismissBox(onDismissed: () -> Unit, userSwipeEnabled: Boolean = true, content: @Composable BoxScope.(isBackground: Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA || !LocalSwipeEnabled.current) {
        Box(Modifier.fillMaxSize()) { content(false) }
    } else {
        MaterialSwipeToDismissBox(onDismissed = onDismissed, userSwipeEnabled = userSwipeEnabled, backgroundScrimColor = Color.Transparent, content = content)
    }
}
