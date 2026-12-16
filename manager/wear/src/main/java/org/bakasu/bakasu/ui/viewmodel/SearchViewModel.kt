package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bakasu.bakasu.domain.GetSearchHistoryUseCase
import org.bakasu.bakasu.domain.SaveSearchHistoryUseCase

class SearchViewModel(
    private val scope: String,
    getHistory: GetSearchHistoryUseCase,
    private val saveHistory: SaveSearchHistoryUseCase,
) : ViewModel() {
    private val mutableHistory = MutableStateFlow(getHistory(scope))
    val history = mutableHistory.asStateFlow()

    fun record(query: String) {
        val value = query.trim()
        if (value.isEmpty()) return
        val recent = (listOf(value) + mutableHistory.value).distinct().take(10)
        mutableHistory.value = recent
        saveHistory(scope, recent)
    }

    fun remove(query: String) {
        val recent = mutableHistory.value.filterNot { it == query.trim() }
        mutableHistory.value = recent
        saveHistory(scope, recent)
    }
}
