package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.DownloadState
import org.bakasu.bakasu.ui.viewmodel.DownloadsViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadPhase
import org.bakasu.bakasu.ui.viewmodel.moduleDownloadPhase
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.CatalogModuleIcon
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.ModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun DownloadsPage(onBack: () -> Unit, onOpen: (Route.Download) -> Unit) {
    val viewModel = koinViewModel<DownloadsViewModel>()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    DownloadsPage(downloads, onBack, viewModel::remove, viewModel::clear, { onOpen(Route.Download(it.module?.moduleId.orEmpty(), it.id)) })
}

@Composable
private fun DownloadsPage(
    downloads: List<DownloadState>,
    onBack: () -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onOpen: (DownloadState) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    var pendingRemoval by remember { mutableStateOf<Int?>(null) }
    val deleteLabel = stringResource(R.string.delete)
    val removeDialog = rememberConfirmDialog(
        stringResource(AppR.string.wear_download_remove_title),
        stringResource(AppR.string.wear_download_remove_message),
        destructive = true,
        onConfirm = { pendingRemoval?.let(onRemove) },
    )
    val clearDialog = rememberConfirmDialog(
        stringResource(AppR.string.wear_download_clear_all),
        stringResource(AppR.string.wear_download_clear_message),
        destructive = true,
        onConfirm = onClear,
    )
    ScreenList(
        onBack = onBack,
        listState = listState,
        onConfirm = (clearDialog::show).takeIf { downloads.isNotEmpty() },
        confirmLabel = stringResource(AppR.string.wear_download_clear_all).takeIf { downloads.isNotEmpty() },
    ) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_downloads)) }
        if (downloads.isEmpty()) item { EmptyState(spec, Icons.Rounded.Download, stringResource(AppR.string.wear_downloads_empty)) }
        items(downloads, key = { it.id }) { task ->
            ModuleSwipeActions(
                spec,
                listState.isScrollInProgress,
                primary = IconAction(Icons.Rounded.Delete, deleteLabel, {
                    pendingRemoval = task.id
                    removeDialog.show()
                }, destructive = true),
                content = {
                    SettingsJumpPageWidget(
                        spec = spec,
                        title = task.module?.name?.takeIf { it.isNotBlank() } ?: task.fileName,
                        onClick = { onOpen(task) },
                        transformed = false,
                        iconContent = { DownloadModuleIcon(task) },
                        secondaryLabelContent = {
                            val phase = task.moduleDownloadPhase
                            AutoMarqueeText(
                                when (phase) {
                                    ModuleDownloadPhase.DOWNLOADING -> if (task.totalBytes > 0) {
                                        stringResource(
                                            AppR.string.wear_download_percent,
                                            task.progress,
                                        )
                                    } else {
                                        stringResource(AppR.string.wear_downloading)
                                    }

                                    ModuleDownloadPhase.COMPLETED -> stringResource(R.string.download_complete_title)

                                    ModuleDownloadPhase.VERIFY_FAILED -> stringResource(AppR.string.wear_download_verify_failed)

                                    ModuleDownloadPhase.FAILED -> stringResource(R.string.download_failed_title)
                                },
                                maxLines = 2,
                            )
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun DownloadModuleIcon(task: DownloadState) {
    CatalogModuleIcon(task.module?.iconUrl, task.module?.iconOrigin, ButtonDefaults.IconSize)
}
