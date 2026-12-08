package org.bakasu.bakasu.ui.wear.screen.susfs

import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.wear.WearOperationsPage
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.wear.R as WearR

internal enum class WearSuSFSPanelAction { Add, Import, Refresh, Retry }

internal fun WearRoute.Operations.suSFSPanelActions(canRetryUidLoad: Boolean = false): List<WearSuSFSPanelAction> = when (page) {
    WearOperationsPage.SuSFSSection -> when (WearSuSFSSection.valueOf(susfsSection)) {
        WearSuSFSSection.Standard -> listOf(WearSuSFSPanelAction.Refresh)
        else -> listOf(WearSuSFSPanelAction.Add, WearSuSFSPanelAction.Refresh)
    }

    WearOperationsPage.SuSFSAdd -> when (WearSuSFSSection.valueOf(susfsSection)) {
        WearSuSFSSection.Path, WearSuSFSSection.Kstat, WearSuSFSSection.Map -> listOf(WearSuSFSPanelAction.Import)
        else -> emptyList()
    }

    WearOperationsPage.SuSFSUidFilter -> if (canRetryUidLoad) listOf(WearSuSFSPanelAction.Retry) else emptyList()

    else -> emptyList()
}

internal fun WearRoute.suSFSOperations(canRetryUidLoad: Boolean = false): WearRoute.Operations? = when (this) {
    WearRoute.SuSFS, WearRoute.SuSFSStatus -> WearRoute.Operations(WearOperationsPage.SuSFS)
    is WearRoute.SuSFSSection -> WearRoute.Operations(WearOperationsPage.SuSFSSection, section)
    is WearRoute.SuSFSAdd -> WearRoute.Operations(WearOperationsPage.SuSFSAdd, section)
    is WearRoute.SuSFSUidFilter -> WearRoute.Operations(WearOperationsPage.SuSFSUidFilter, filter)
    else -> null
}?.takeIf { it.page == WearOperationsPage.SuSFS || it.suSFSPanelActions(canRetryUidLoad).isNotEmpty() }

internal fun SuSFSUiAction.wearFeedbackResource(success: Boolean): Int {
    if (!success) return if (this is SuSFSUiAction.ExportConfig) R.string.susfs_operation_failed else WearR.string.wear_susfs_incomplete
    return when (this) {
        is SuSFSUiAction.RemoveSusPath, is SuSFSUiAction.RemoveSusKstat,
        is SuSFSUiAction.RemoveOpenRedirect, is SuSFSUiAction.RemoveSusMap,
        is SuSFSUiAction.SetEnabled, is SuSFSUiAction.ImportConfig,
        is SuSFSUiAction.RestoreDefault,
        -> WearR.string.wear_susfs_saved_restart

        is SuSFSUiAction.SetCmdlineOrBootconfig -> if (path.isBlank()) WearR.string.wear_susfs_saved_restart else WearR.string.wear_susfs_applied

        is SuSFSUiAction.ExportConfig -> R.string.susfs_backup_export_success

        else -> WearR.string.wear_susfs_applied
    }
}
