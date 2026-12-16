package org.bakasu.bakasu.ui.wear.screen.susfs

import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.wear.OperationsPage
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.wear.R as AppR

enum class SuSFSPanelAction { Add, Import, Refresh, Retry }

fun Route.Operations.susfsPanelActions(canRetryUidLoad: Boolean = false): List<SuSFSPanelAction> = when (page) {
    OperationsPage.SuSFSSection -> when (SuSFSSection.valueOf(susfsSection)) {
        SuSFSSection.Standard -> listOf(SuSFSPanelAction.Refresh)
        else -> listOf(SuSFSPanelAction.Add, SuSFSPanelAction.Refresh)
    }

    OperationsPage.SuSFSAdd -> when (SuSFSSection.valueOf(susfsSection)) {
        SuSFSSection.Path, SuSFSSection.Kstat, SuSFSSection.Map -> listOf(SuSFSPanelAction.Import)
        else -> emptyList()
    }

    OperationsPage.SuSFSUidFilter -> if (canRetryUidLoad) listOf(SuSFSPanelAction.Retry) else emptyList()

    else -> emptyList()
}

fun Route.susfsOperations(canRetryUidLoad: Boolean = false): Route.Operations? = when (this) {
    Route.SuSFS, Route.SuSFSStatus -> Route.Operations(OperationsPage.SuSFS)
    is Route.SuSFSSection -> Route.Operations(OperationsPage.SuSFSSection, section)
    is Route.SuSFSAdd -> Route.Operations(OperationsPage.SuSFSAdd, section)
    is Route.SuSFSUidFilter -> Route.Operations(OperationsPage.SuSFSUidFilter, filter)
    else -> null
}?.takeIf { it.page == OperationsPage.SuSFS || it.susfsPanelActions(canRetryUidLoad).isNotEmpty() }

fun SuSFSUiAction.feedbackResource(success: Boolean): Int {
    if (!success) return if (this is SuSFSUiAction.ExportConfig) R.string.susfs_operation_failed else AppR.string.wear_susfs_incomplete
    return when (this) {
        is SuSFSUiAction.RemoveSusPath, is SuSFSUiAction.RemoveSusKstat,
        is SuSFSUiAction.RemoveOpenRedirect, is SuSFSUiAction.RemoveSusMap,
        is SuSFSUiAction.SetEnabled, is SuSFSUiAction.ImportConfig,
        is SuSFSUiAction.RestoreDefault,
        -> AppR.string.wear_susfs_saved_restart

        is SuSFSUiAction.SetCmdlineOrBootconfig -> if (path.isBlank()) AppR.string.wear_susfs_saved_restart else AppR.string.wear_susfs_applied

        is SuSFSUiAction.ExportConfig -> R.string.susfs_backup_export_success

        else -> AppR.string.wear_susfs_applied
    }
}
