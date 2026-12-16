package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Text
import java.text.DateFormat
import java.util.Date
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.DownloadState
import org.bakasu.bakasu.domain.model.DownloadStatus
import org.bakasu.bakasu.ui.viewmodel.DownloadsViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadPhase
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadUiState
import org.bakasu.bakasu.ui.viewmodel.formatFileSize
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.CatalogModuleIcon
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.ModuleDownloadScreen
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun DownloadDetailPage(route: Route.Download, onBack: () -> Unit, onInstall: (String) -> Unit) {
    val viewModel = koinViewModel<DownloadsViewModel>()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    var downloadId by rememberSaveable(route) { mutableStateOf(route.downloadId) }
    val task = if (downloadId != null) downloads.firstOrNull { it.id == downloadId } else downloads.firstOrNull { it.module?.moduleId == route.moduleId }
    DownloadDetailContent(task, onBack, { it.resultUri?.let(onInstall) }) {
        downloadId = viewModel.retry(it) ?: downloadId
    }
}

@Composable
private fun DownloadDetailContent(
    task: DownloadState?,
    onBack: () -> Unit,
    onInstall: (DownloadState) -> Unit,
    onRetry: (DownloadState) -> Unit,
) {
    val progress = ModuleDownloadUiState().withDownload(task)
    if (task != null && progress.phase == ModuleDownloadPhase.DOWNLOADING) {
        ModuleDownloadScreen(
            task.module?.name ?: task.fileName,
            progress,
            fraction = { progress.fraction ?: 0f },
            iconUrl = task.module?.iconUrl,
            iconOrigin = task.module?.iconOrigin,
        )
        return
    }
    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, task?.module?.name ?: stringResource(AppR.string.wear_downloads)) }
        if (task == null) {
            item { EmptyState(spec, Icons.Rounded.Download, stringResource(AppR.string.wear_download_record_missing)) }
        } else {
            item {
                InfoCard(spec) {
                    CatalogModuleIcon(task.module?.iconUrl, task.module?.iconOrigin)
                    Text(stringResource(if (progress.failed) R.string.download_failed_title else R.string.download_complete_title))
                    if (progress.failed) Text(stringResource(progress.failureMessage, task.fileName))
                    Text(stringResource(AppR.string.wear_download_size, formatFileSize(task.downloadedBytes), if (task.totalBytes > 0) formatFileSize(task.totalBytes) else stringResource(R.string.unknown)))
                    if (task.totalBytes > 0) Text(stringResource(AppR.string.wear_download_percent, task.progress))
                }
            }
            item { InfoCard(spec) { InfoRow(Icons.AutoMirrored.Rounded.InsertDriveFile, stringResource(AppR.string.wear_download_file), task.fileName) } }
            item { InfoCard(spec) { InfoRow(Icons.Rounded.Schedule, stringResource(AppR.string.wear_download_started), DateFormat.getDateTimeInstance().format(Date(task.startedAt))) } }
            item {
                if (progress.failed) {
                    ActionButton(spec, Icons.Rounded.Refresh, stringResource(R.string.network_retry), { onRetry(task) })
                } else {
                    ActionButton(spec, Icons.Rounded.Download, stringResource(R.string.install), { onInstall(task) })
                }
            }
        }
    }
}
