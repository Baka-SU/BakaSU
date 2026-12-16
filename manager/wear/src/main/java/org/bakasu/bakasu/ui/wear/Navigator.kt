package org.bakasu.bakasu.ui.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import org.bakasu.bakasu.domain.model.HomeDashboardState

class Navigator(
    val backStack: NavBackStack<NavKey>,
    private val onChange: () -> Unit,
    private val onLeave: (Route) -> Unit,
    private val onExit: () -> Unit,
) {
    private val searchResets = mutableMapOf<Any, () -> Unit>()
    val searchCleanup = NavEntryDecorator<NavKey>(onPop = { key -> searchResets.remove(key)?.invoke() }) { entry -> entry.Content() }

    @Composable
    fun ClearSearchOnPop(route: Route, reset: () -> Unit) {
        SideEffect { searchResets[route.toString()] = reset }
    }

    var searchSubmission: SearchSubmission? = null
    var searchInputVisit by mutableIntStateOf(0)
        private set
    val contentTop: Route? get() = backStack.lastOrNull { it !is Route.Operations } as Route?
    val top: Route? get() = backStack.lastOrNull() as Route?

    fun operationsFor(route: Route): Route.Operations? {
        val index = backStack.indexOf(route)
        return if (index >= 0) backStack.getOrNull(index + 1) as? Route.Operations else null
    }

    fun open(route: Route) {
        onChange()
        if (top == route) return
        if (route in listOf(
                Route.AppSearch,
                Route.ModuleSearch,
                Route.ModuleRepoSearch,
                Route.LogSearch,
                Route.TemplateSearch,
                Route.UmountSearch,
                Route.DynamicManagerSearch,
            ) || route is Route.AppProfileTemplateSearch
        ) {
            val previous = backStack.indexOfLast {
                it == route || it is Route.AppProfileTemplateSearch && route is Route.AppProfileTemplateSearch &&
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

    fun replace(route: Route) {
        back()
        open(route)
    }

    fun closeUnavailable(home: HomeDashboardState) {
        if (!home.isInitialDataLoaded) return
        closeUnavailable(home.systemStatus.isFullFeatured, home.systemInfo.susfsEnabled, home.systemStatus.isRootAvailable)
    }

    fun closeUnavailable(fullFeatured: Boolean, susfs: Boolean, rootAvailable: Boolean) {
        val lost = backStack.any {
            (it as Route).needsRoot && !fullFeatured || it == Route.SuSFS && !susfs ||
                it is Route.Operations && !(if (it.page == OperationsPage.Home) rootAvailable else fullFeatured)
        }
        if (lost) {
            onChange()
            backStack.retainAll { it == Route.Main }
        }
    }

    inner class SearchSubmission(val input: Route, private val source: List<NavKey>, private val visit: Int) {
        fun submit(results: Route, query: String, search: (String) -> Unit = {}) {
            if (query.isBlank() || searchSubmission !== this || visit != searchInputVisit || top != input || backStack.dropLast(1) != source) return
            val firstResult = source.indexOfFirst { previous ->
                when (results) {
                    is Route.UmountSearchResults -> previous is Route.UmountSearchResults

                    is Route.AppProfileTemplateResults ->
                        previous is Route.AppProfileTemplateResults &&
                            previous.uid == results.uid && previous.packageName == results.packageName

                    else -> previous == results
                }
            }
            searchSubmission = null
            if (firstResult >= 0) backStack.subList(firstResult, backStack.lastIndex).clear()
            search(query.trim())
            open(results)
        }
    }
}

@Composable
fun rememberSearchSubmission(navigator: Navigator, input: Route): Navigator.SearchSubmission {
    val active = navigator.top == input
    return remember(navigator, input, navigator.searchInputVisit, active) {
        navigator.SearchSubmission(
            input,
            navigator.backStack.dropLast(1),
            navigator.searchInputVisit,
        ).also { if (navigator.top == input) navigator.searchSubmission = it }
    }
}

@Composable
fun rememberNavigator(onChange: () -> Unit = {}, onLeave: (Route) -> Unit = {}, onExit: () -> Unit, initialRoute: Route = Route.Main): Navigator {
    val backStack = rememberNavBackStack(initialRoute)
    val change by rememberUpdatedState(onChange)
    val leave by rememberUpdatedState(onLeave)
    val exit by rememberUpdatedState(onExit)
    return remember(backStack) { Navigator(backStack, { change() }, { leave(it) }, { exit() }) }
}
