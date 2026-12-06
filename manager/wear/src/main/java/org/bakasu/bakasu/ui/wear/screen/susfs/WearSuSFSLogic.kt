package org.bakasu.bakasu.ui.wear.screen.susfs

import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.SusKstatStatically
import org.bakasu.bakasu.domain.model.SusKstatType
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

internal val WearSuSFSKstatFields = listOf(
    R.string.susfs_kstat_field_ino, R.string.susfs_kstat_field_dev, R.string.susfs_kstat_field_nlink,
    R.string.susfs_kstat_field_size, R.string.susfs_kstat_field_atime, R.string.susfs_kstat_field_atime_nsec,
    R.string.susfs_kstat_field_mtime, R.string.susfs_kstat_field_mtime_nsec, R.string.susfs_kstat_field_ctime,
    R.string.susfs_kstat_field_ctime_nsec, R.string.susfs_kstat_field_blocks, R.string.susfs_kstat_field_blksize,
)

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

internal sealed interface WearSuSFSInput {
    data class Valid(val paths: List<String>, val statically: SusKstatStatically?) : WearSuSFSInput
    data class Invalid(val message: Int, val field: Int) : WearSuSFSInput
}

internal fun parseWearSuSFSInput(
    section: WearSuSFSSection,
    path: String,
    redirected: String,
    type: SusKstatType,
    staticValues: List<String>,
): WearSuSFSInput {
    val paths = path.lineSequence().map { it.replace("\uFEFF", "").trim() }
        .filter { it.isNotEmpty() && !it.startsWith("//") && !it.startsWith('#') }.toList()
    val values = staticValues.mapIndexed { index, value ->
        if (index == 2) value.trim().toUIntOrNull()?.toLong() else value.trim().toLongOrNull()
    }
    if (paths.isEmpty()) return WearSuSFSInput.Invalid(WearR.string.wear_susfs_path_required, R.string.susfs_entry_path_label)
    if (paths.any { !it.startsWith('/') }) return WearSuSFSInput.Invalid(WearR.string.wear_susfs_path_absolute, R.string.susfs_entry_path_label)
    if (section == WearSuSFSSection.Redirect) {
        if (paths.size != 1) return WearSuSFSInput.Invalid(WearR.string.wear_susfs_redirect_count, R.string.susfs_entry_path_label)
        if (!redirected.startsWith('/')) return WearSuSFSInput.Invalid(WearR.string.wear_susfs_path_absolute, R.string.susfs_redirect_redirected_path)
    }
    if (section == WearSuSFSSection.Kstat && type == SusKstatType.Statically) {
        val invalidIndex = staticValues.indices.firstOrNull { staticValues[it].isNotBlank() && values[it] == null }
        if (invalidIndex != null) return WearSuSFSInput.Invalid(if (invalidIndex == 2) WearR.string.wear_susfs_nlink_invalid else WearR.string.wear_susfs_number_invalid, WearSuSFSKstatFields[invalidIndex])
    }
    return WearSuSFSInput.Valid(
        paths,
        if (section == WearSuSFSSection.Kstat && type == SusKstatType.Statically) {
            SusKstatStatically(
                values[0], values[1], values[2], values[3], values[4], values[5],
                values[6], values[7], values[8], values[9], values[10], values[11],
            )
        } else {
            null
        },
    )
}

internal fun wearSuSFSCmdlineError(path: String): Int? = if (path.isNotEmpty() && !path.startsWith('/')) WearR.string.wear_susfs_path_absolute else null

internal fun SusKstatStatically.wearValues(): List<Pair<Int, Long?>> = WearSuSFSKstatFields.zip(
    listOf(ino, dev, nlink, size, atime, atime_nsec, mtime, mtime_nsec, ctime, ctime_nsec, blocks, blksize),
)
