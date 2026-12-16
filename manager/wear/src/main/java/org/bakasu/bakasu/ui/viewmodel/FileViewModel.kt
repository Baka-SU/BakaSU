package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bakasu.bakasu.data.file.Directory
import org.bakasu.bakasu.data.file.FileException
import org.bakasu.bakasu.data.file.FileProvider
import org.bakasu.bakasu.data.file.FileRepository

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

data class FileUiState(
    val directory: Directory? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val failed: Boolean = false,
    val storagePermissionRequired: Boolean = false,
    val name: String = "",
)
sealed interface FileEvent {
    data class Picked(val uri: String) : FileEvent
}

class FileViewModel(private val repository: FileRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(FileUiState())
    val state = mutableState.asStateFlow()
    private val mutableEvents = MutableSharedFlow<FileEvent>()
    val events = mutableEvents.asSharedFlow()
    private var task: Job? = null
    fun setName(name: String) {
        mutableState.update { it.copy(name = name) }
    }
    fun load(path: String?, mimeTypes: List<String>, directoriesOnly: Boolean) = submit {
        val directory = repository.list(path, mimeTypes, directoriesOnly) { permissionRequired ->
            mutableState.update { it.copy(storagePermissionRequired = permissionRequired) }
        }
        mutableState.update { it.copy(directory = directory) }
    }
    fun select(path: String) = submit { mutableEvents.emit(FileEvent.Picked(FileProvider.uriFor(path).toString())) }
    fun create() = submit {
        val current = state.value
        val path = repository.newFile(requireNotNull(current.directory).path, current.name)
        mutableEvents.emit(FileEvent.Picked(FileProvider.uriFor(path).toString()))
    }
    fun clearError() {
        mutableState.update { it.copy(error = null, failed = false) }
    }
    private fun submit(block: suspend () -> Unit) {
        if (task?.isActive == true) return
        task = viewModelScope.launch {
            mutableState.update { it.copy(loading = true, error = null, failed = false) }
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update { it.copy(error = (error as? FileException)?.message, failed = true) }
            } finally {
                mutableState.update { it.copy(loading = false) }
            }
        }
    }
}
