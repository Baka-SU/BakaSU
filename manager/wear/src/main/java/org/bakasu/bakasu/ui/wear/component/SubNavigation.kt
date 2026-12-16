package org.bakasu.bakasu.ui.wear.component

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.LocalScreenIsActive
import org.bakasu.bakasu.ui.wear.Navigator
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.withPageTransitions

val LocalSubPageTitle = compositionLocalOf<String?> { null }

@Composable
fun SubNavigation(
    navigator: Navigator,
    operationsFor: ((Route) -> Route.Operations?)? = null,
    operationsContent: @Composable (operations: Route.Operations, onClose: () -> Unit, onClosing: () -> Unit) -> Unit = { _, _, _ -> },
    content: @Composable (Route) -> Unit,
) {
    val hints = remember { OperationsHintRegistry() }
    val activeHint = hints[navigator.contentTop]
    val active = LocalScreenIsActive.current
    val amount = animatedHintAmount(active && navigator.top !is Route.Operations && activeHint?.state?.visible == true)
    CompositionLocalProvider(LocalHintState provides null) {
        Box(Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = if (operationsFor == null) navigator.backStack else navigator.backStack.filterNot { it is Route.Operations },
                modifier = Modifier.fillMaxSize(),
                onBack = navigator::back,
                sceneStrategies = listOf(rememberOperationsSceneStrategy(isUserSwipeEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA || LocalSwipeEnabled.current && navigator.top !is Route.Operations)),
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                entryProvider = withPageTransitions(
                    { route ->
                        NavEntry(route) {
                            val page = it as Route
                            val title = if (page == navigator.backStack.first()) {
                                LocalSubPageTitle.current
                            } else {
                                stringResource(page.titleResource)
                            }
                            CompositionLocalProvider(LocalSubPageTitle provides title) { content(page) }
                        }
                    },
                    { route, page ->
                        val pageContent: @Composable () -> Unit = {
                            Background { page() }
                        }
                        if (operationsFor == null) {
                            pageContent()
                            return@withPageTransitions
                        }
                        val menu = navigator.operationsFor(route as Route)
                        val operations = menu ?: operationsFor(route)
                        OperationsHost(
                            hintRegistry = hints,
                            hintKey = route,
                            hintActive = active && route == navigator.contentTop,
                            menuKey = operations?.let { "${it.page}:${it.susfsSection}" },
                            menuOpen = menu != null,
                            menuActive = menu != null && navigator.top == menu,
                            menuContent = { onClosing ->
                                if (operations != null) {
                                    operationsContent(operations, {
                                        if (menu != null && navigator.top == menu) navigator.back()
                                    }, onClosing)
                                }
                            },
                            content = pageContent,
                        )
                    },
                ),
            )
            OperationsHintOverlay({ amount.value }, { activeHint?.pull?.floatValue ?: 0f }, activeHint?.state?.title)
        }
        if (operationsFor != null) {
            OperationsBackHandler(LocalScreenIsActive.current && navigator.top is Route.Operations, blockRightSwipe = true, onBack = navigator::back)
        }
    }
}
