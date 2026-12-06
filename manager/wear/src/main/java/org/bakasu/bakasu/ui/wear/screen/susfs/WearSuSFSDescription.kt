package org.bakasu.bakasu.ui.wear.screen.susfs

import org.bakasu.bakasu.R
import org.bakasu.bakasu.wear.R as WearR

internal enum class WearSuSFSDescription(val title: Int, val summary: Int, val paragraphs: List<Int>) {
    Logging(R.string.susfs_standard_logging, WearR.string.wear_susfs_logging_summary, listOf(R.string.susfs_standard_logging_desc)),
    Avc(R.string.susfs_standard_avc_log_spoofing, WearR.string.wear_susfs_avc_summary, listOf(R.string.susfs_standard_avc_log_spoofing_desc)),
    Mounts(R.string.susfs_standard_hide_sus_mnts, WearR.string.wear_susfs_mounts_summary, listOf(R.string.susfs_standard_hide_sus_mnts_desc)),
    Path(R.string.susfs_tab_sus_path, R.string.susfs_tab_sus_path, listOf(R.string.sus_loop_paths_description_text)),
    Kstat(
        R.string.kstat_config_description_title,
        R.string.kstat_config_description_title,
        listOf(
            R.string.kstat_config_description_add,
            R.string.kstat_config_description_update,
            R.string.kstat_config_description_update_full_clone,
            R.string.kstat_config_description_add_statically,
        ),
    ),
    Redirect(
        R.string.susfs_tab_open_redirect,
        R.string.susfs_tab_open_redirect,
        listOf(
            R.string.susfs_redirect_description,
            R.string.susfs_redirect_uid_schemes_description,
            R.string.susfs_redirect_important_notes,
        ),
    ),
    Map(R.string.susfs_tab_sus_map, R.string.susfs_tab_sus_map, listOf(R.string.sus_maps_description_text)),
    PriorityUid(R.string.susfs_priority_uid_filter_title, R.string.susfs_priority_uid_filter_title, listOf(R.string.susfs_priority_uid_filter_description)),
    PathUid(R.string.susfs_sus_path_uid_filter_title, R.string.susfs_sus_path_uid_filter_title, listOf(R.string.susfs_sus_path_uid_filter_description)),
}

internal val WearSuSFSSection.description: WearSuSFSDescription?
    get() = when (this) {
        WearSuSFSSection.Path -> WearSuSFSDescription.Path
        WearSuSFSSection.Kstat -> WearSuSFSDescription.Kstat
        WearSuSFSSection.Redirect -> WearSuSFSDescription.Redirect
        WearSuSFSSection.Map -> WearSuSFSDescription.Map
        WearSuSFSSection.Standard -> null
    }
