package org.bakasu.bakasu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.UmountPath
import org.bakasu.bakasu.domain.usecase.AddUmountPathUseCase
import org.bakasu.bakasu.domain.usecase.ObserveUmountStateUseCase
import org.bakasu.bakasu.domain.usecase.RefreshUmountPathsUseCase
import org.bakasu.bakasu.domain.usecase.RemoveUmountPathUseCase

data class UmountManagerUiState(
    val umountPaths: List<UmountPath> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
)

sealed interface UmountManagerUiAction {
    data class Refresh(val force: Boolean = false) : UmountManagerUiAction
    data class Remove(val entry: UmountPath) : UmountManagerUiAction
    data class Add(val path: String, val flags: Int) : UmountManagerUiAction {
        companion object {
            fun fromInput(path: String, flags: String): Add? {
                if (path.isBlank()) return null
                return Add(path, flags.toIntOrNull() ?: 0)
            }
        }
    }
}

sealed interface UmountManagerUiEvent {
    data class Message(val message: String, val success: Boolean = true, val added: Boolean = false) : UmountManagerUiEvent
}

class UmountManagerScreenViewModel(
    private val context: Context,
    observeState: ObserveUmountStateUseCase,
    private val refreshPaths: RefreshUmountPathsUseCase,
    private val addPath: AddUmountPathUseCase,
    private val removePath: RemoveUmountPathUseCase,
) : ViewModel() {
    private val mutableEvents = MutableSharedFlow<UmountManagerUiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<UmountManagerUiEvent> = mutableEvents.asSharedFlow()

    val state: StateFlow<UmountManagerUiState> = observeState()
        .map { source ->
            UmountManagerUiState(
                umountPaths = source.paths,
                isLoading = source.isLoading,
                isRefreshing = source.isRefreshing,
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UmountManagerUiState())
    val uiState: StateFlow<UmountManagerUiState> = state

    fun dispatch(action: UmountManagerUiAction) {
        when (action) {
            is UmountManagerUiAction.Refresh -> viewModelScope.launch { refreshPaths() }

            is UmountManagerUiAction.Remove -> submit(
                command = { removePath(action.entry) },
                successMessage = R.string.umount_path_removed,
            )

            is UmountManagerUiAction.Add -> submit(
                command = { addPath(action.path, action.flags) },
                successMessage = R.string.umount_path_added,
                added = true,
            )
        }
    }

    private fun submit(
        command: suspend () -> Result<Unit>,
        successMessage: Int,
        added: Boolean = false,
    ) {
        viewModelScope.launch {
            val success = command().isSuccess
            val message = if (success) successMessage else R.string.operation_failed
            mutableEvents.emit(UmountManagerUiEvent.Message(context.getString(message), success, added))
        }
    }
}
