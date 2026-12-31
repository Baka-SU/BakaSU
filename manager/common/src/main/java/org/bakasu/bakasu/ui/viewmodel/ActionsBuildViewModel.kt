package org.bakasu.bakasu.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsMessage
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.actionsMessage
import org.bakasu.bakasu.domain.usecase.PrepareActionsBuildUseCase

data class ActionsBuildReview(
    val module: InstalledModule,
    val artifact: ActionsArtifact,
    val prepared: ActionsUpdates.Prepared,
    val selected: Boolean,
)

data class ActionsBuildUiState(
    val runs: List<ActionsUpdates.RecentRun> = emptyList(),
    val loading: Boolean = true,
    val message: ActionsMessage? = null,
    val preparing: Boolean = false,
    val review: ActionsBuildReview? = null,
    val failure: ActionsMessage? = null,
)

class ActionsBuildViewModel(private val prepareActionsBuild: PrepareActionsBuildUseCase) : ViewModel() {
    private val mutableState = MutableStateFlow(ActionsBuildUiState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    fun load(moduleId: String, source: ActionsSource) {
        job?.cancel()
        mutableState.update { it.copy(runs = emptyList(), loading = true, message = null) }
        job = viewModelScope.launch {
            try {
                val runs = prepareActionsBuild.recentRuns(moduleId, source)
                mutableState.update { it.copy(runs = runs, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(loading = false, message = e.actionsMessage(R.string.actions_runs_error)) }
            }
        }
    }

    fun prepare(module: InstalledModule, selection: ActionsUpdates.BuildSelection?, selected: ActionsArtifact?) {
        if (mutableState.value.preparing || mutableState.value.review != null) return
        mutableState.update { it.copy(preparing = true, failure = null) }
        viewModelScope.launch {
            val result = prepareActionsBuild(module, selection, selected)
            mutableState.update { current ->
                result.fold(
                    onSuccess = { (artifact, prepared) ->
                        current.copy(preparing = false, review = ActionsBuildReview(module, artifact, prepared, selected = selection != null))
                    },
                    onFailure = { current.copy(preparing = false, failure = it.actionsMessage(R.string.actions_download_error)) },
                )
            }
        }
    }

    fun clearFailure() = mutableState.update { it.copy(failure = null) }

    // The caller becomes responsible for the prepared ZIP.
    fun takeReview(): Uri? {
        val uri = mutableState.value.review?.prepared?.uri
        mutableState.update { it.copy(review = null) }
        return uri
    }

    fun discardReview(failure: ActionsMessage? = null) {
        takeReview()?.let(prepareActionsBuild::release)
        mutableState.update { it.copy(failure = failure) }
    }

    override fun onCleared() = discardReview()
}
