package org.bakasu.bakasu.ui.viewmodel

import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.DownloadState
import org.bakasu.bakasu.domain.model.DownloadStatus
import org.bakasu.bakasu.domain.model.DownloadVerificationFailure
import org.bakasu.bakasu.domain.model.ModuleReleaseAsset

enum class ModuleDownloadPhase { DOWNLOADING, FAILED, VERIFY_FAILED, COMPLETED }

/** A null [phase] means no download; [resultUri] is set once the service finishes the download. */
data class ModuleDownloadUiState(
    val asset: ModuleReleaseAsset? = null,
    val phase: ModuleDownloadPhase? = null,
    val downloadedBytes: Long = 0L,
    /** The size the server announced, or -1 when it is unknown. */
    val totalBytes: Long = -1L,
    val resultUri: String? = null,
    val verificationFailure: DownloadVerificationFailure? = null,
) {
    /** Download progress from 0 to 1, or null when the total size is not positive. */
    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    val failed: Boolean
        get() = phase == ModuleDownloadPhase.FAILED || phase == ModuleDownloadPhase.VERIFY_FAILED

    val failureMessage: Int
        get() = verificationFailure?.resId ?: when (phase) {
            ModuleDownloadPhase.VERIFY_FAILED -> R.string.repo_download_verify_failed
            else -> R.string.download_failed_content
        }

    fun withDownload(task: DownloadState?): ModuleDownloadUiState {
        if (task == null) return copy(phase = ModuleDownloadPhase.FAILED, resultUri = null)
        val nextPhase = task.moduleDownloadPhase
        return copy(
            phase = nextPhase,
            downloadedBytes = task.downloadedBytes,
            totalBytes = task.totalBytes.takeIf { it > 0L } ?: totalBytes,
            verificationFailure = task.verificationFailure,
            resultUri = task.resultUri.takeIf { nextPhase == ModuleDownloadPhase.COMPLETED },
        )
    }
}

val DownloadState.moduleDownloadPhase: ModuleDownloadPhase
    get() = when {
        status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PENDING -> ModuleDownloadPhase.DOWNLOADING
        verificationFailure != null -> ModuleDownloadPhase.VERIFY_FAILED
        status == DownloadStatus.COMPLETED && resultUri != null -> ModuleDownloadPhase.COMPLETED
        else -> ModuleDownloadPhase.FAILED
    }
