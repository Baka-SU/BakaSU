package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.domain.model.ActionsMessage
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.actionsMessage
import org.bakasu.bakasu.domain.usecase.PrepareActionsBuildUseCase

data class ActionsBuildUiState(
    val runs: List<ActionsUpdates.RecentRun> = emptyList(),
    val loading: Boolean = true,
    val message: ActionsMessage? = null,
)

class ActionsBuildViewModel(private val prepareActionsBuild: PrepareActionsBuildUseCase) : ViewModel() {
    private val mutableState = MutableStateFlow(ActionsBuildUiState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    fun load(moduleId: String, source: ActionsSource) {
        job?.cancel()
        mutableState.value = ActionsBuildUiState()
        job = viewModelScope.launch {
            val loaded = try {
                ActionsBuildUiState(runs = prepareActionsBuild.recentRuns(moduleId, source), loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ActionsBuildUiState(loading = false, message = e.actionsMessage(R.string.actions_runs_error))
            }
            mutableState.value = loaded
        }
    }
}
