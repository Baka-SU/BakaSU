package org.bakasu.bakasu.ui.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import org.bakasu.bakasu.domain.model.HomeDashboardState

/**
 * The Wear back stack and its rules: a page opens once on top, Back on the first page leaves the
 * app, and pages that need root or SUSFS close when it goes away. [onLeave] runs for the page Back
 * leaves, before it closes; [onChange] runs on every move.
 */
class WearNavigator internal constructor(
    val backStack: NavBackStack<NavKey>,
    private val onChange: () -> Unit,
    private val onLeave: (WearRoute) -> Unit,
    private val onExit: () -> Unit,
) {
    private var searchSubmission: WearSearchSubmission? = null
    internal var searchInputVisit by mutableIntStateOf(0)
        private set

    val contentTop: WearRoute? get() = backStack.lastOrNull { it !is WearRoute.Operations } as WearRoute?

    val top: WearRoute? get() = backStack.lastOrNull() as WearRoute?

    /** A menu belongs only to the page immediately before it, even beneath another page. */
    fun operationsFor(route: WearRoute): WearRoute.Operations? {
        val index = backStack.indexOf(route)
        return if (index >= 0) backStack.getOrNull(index + 1) as? WearRoute.Operations else null
    }

    fun open(route: WearRoute) {
        onChange()
        if (top == route) return
        if (route in listOf(
                WearRoute.AppSearch,
                WearRoute.ModuleSearch,
                WearRoute.ModuleRepoSearch,
                WearRoute.LogSearch,
                WearRoute.TemplateSearch,
                WearRoute.UmountSearch,
                WearRoute.DynamicManagerSearch,
            ) || route is WearRoute.AppProfileTemplateSearch
        ) {
            val previous = backStack.indexOfLast {
                it == route || it is WearRoute.AppProfileTemplateSearch && route is WearRoute.AppProfileTemplateSearch &&
                    it.uid == route.uid && it.packageName == route.packageName
            }
            if (previous >= 0) {
                while (backStack.lastIndex > previous) back()
                return
            }
            searchInputVisit++
        }
        backStack.add(route)
    }

    fun back() {
        onChange()
        if (searchSubmission?.input == top) searchSubmission = null
        top?.let(onLeave)
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) else onExit()
    }

    /** Replaces the top page, so Back from [route] returns to the page below it. */
    fun replace(route: WearRoute) {
        back()
        open(route)
    }

    /** Initial false capability defaults must not discard the restored back stack. */
    fun closeUnavailable(home: HomeDashboardState) {
        if (!home.isInitialDataLoaded) return
        closeUnavailable(home.systemStatus.isFullFeatured, home.systemInfo.susfsEnabled, home.systemStatus.isRootAvailable)
    }

    /** Closes every page once root or SUSFS, which it needs, is no longer available. */
    fun closeUnavailable(fullFeatured: Boolean, susfs: Boolean, rootAvailable: Boolean) {
        val lost = backStack.any {
            (it as WearRoute).needsRoot && !fullFeatured || it == WearRoute.SuSFS && !susfs ||
                it is WearRoute.Operations && !(if (it.page == WearOperationsPage.Home) rootAvailable else fullFeatured)
        }
        if (lost) {
            onChange()
            backStack.retainAll { it == WearRoute.Main }
        }
    }

    /** One input visit owns a single commit, including callbacks during its exit animation. */
    internal fun searchSubmission(input: WearRoute): WearSearchSubmission = WearSearchSubmission(input, backStack.dropLast(1), searchInputVisit).also { if (top == input) searchSubmission = it }

    internal inner class WearSearchSubmission(val input: WearRoute, private val source: List<NavKey>, private val visit: Int) {
        fun submit(results: WearRoute, query: String, search: (String) -> Unit = {}) {
            if (query.isBlank() || searchSubmission !== this || visit != searchInputVisit || top != input || backStack.dropLast(1) != source) return
            val firstResult = source.indexOfFirst { previous ->
                when (results) {
                    is WearRoute.UmountSearchResults -> previous is WearRoute.UmountSearchResults

                    is WearRoute.AppProfileTemplateResults ->
                        previous is WearRoute.AppProfileTemplateResults &&
                            previous.uid == results.uid && previous.packageName == results.packageName

                    else -> previous == results
                }
            }
            // The first result marks this search flow, including histories left by old submissions.
            // Keep the input entry (and its saved draft) below its result. Only legacy result
            // chains below this input need pruning; its original source/menu stays intact.
            searchSubmission = null
            if (firstResult >= 0) backStack.subList(firstResult, backStack.lastIndex).clear()
            search(query.trim())
            open(results)
        }
    }
}

/** A reused NavEntry must still create a fresh transaction for a new input visit. */
@Composable
internal fun rememberWearSearchSubmission(navigator: WearNavigator, input: WearRoute): WearNavigator.WearSearchSubmission {
    val active = navigator.top == input
    return remember(navigator, input, navigator.searchInputVisit, active) { navigator.searchSubmission(input) }
}

@Composable
internal fun rememberWearNavigator(onChange: () -> Unit = {}, onLeave: (WearRoute) -> Unit = {}, onExit: () -> Unit, initialRoute: WearRoute = WearRoute.Main): WearNavigator {
    val backStack = rememberNavBackStack(initialRoute)
    val change by rememberUpdatedState(onChange)
    val leave by rememberUpdatedState(onLeave)
    val exit by rememberUpdatedState(onExit)
    return remember(backStack) { WearNavigator(backStack, { change() }, { leave(it) }, { exit() }) }
}
