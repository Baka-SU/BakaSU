package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bakasu.bakasu.domain.model.DownloadModuleInfo
import org.bakasu.bakasu.domain.model.DownloadStatus
import org.bakasu.bakasu.domain.model.DownloadVerificationFailure
import org.bakasu.bakasu.domain.model.ModuleReleaseAsset
import org.bakasu.bakasu.domain.usecase.EnqueueDownloadUseCase
import org.bakasu.bakasu.domain.usecase.ObserveDownloadUseCase

/** Observes a service-owned download; leaving its route does not cancel the transfer. */
class ModuleDownloadViewModel(
    private val enqueue: EnqueueDownloadUseCase,
    private val observe: ObserveDownloadUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ModuleDownloadUiState())
    val state: StateFlow<ModuleDownloadUiState> = mutableState.asStateFlow()
    private var job: Job? = null

    fun start(asset: ModuleReleaseAsset, module: DownloadModuleInfo? = null) {
        if (job?.isActive == true) return
        if (asset.verificationRequired && asset.expected == null) {
            mutableState.value = ModuleDownloadUiState(asset, ModuleDownloadPhase.VERIFY_FAILED)
            return
        }
        val knownSize = asset.expected?.size ?: asset.size?.takeIf { it > 0L }
            ?: mutableState.value.takeIf { it.asset == asset }?.totalBytes ?: -1L
        mutableState.value = ModuleDownloadUiState(asset, ModuleDownloadPhase.DOWNLOADING, totalBytes = knownSize)
        job = viewModelScope.launch {
            try {
                // The service keeps enforcing published integrity even after this page closes.
                val id = enqueue(asset.downloadUrl, asset.name, asset.expected, module)
                observe(id).first { task ->
                    val progress = mutableState.value.withDownload(task)
                    mutableState.value = progress
                    progress.phase != ModuleDownloadPhase.DOWNLOADING
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(phase = ModuleDownloadPhase.FAILED) }
            }
        }
    }
}
