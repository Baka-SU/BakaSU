package org.bakasu.bakasu.ui.wear.screen.susfs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.SuSFSConfig
import org.bakasu.bakasu.domain.model.SusKstatType
import org.bakasu.bakasu.domain.model.UidScheme
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SusKstatOperation
import org.bakasu.bakasu.ui.wear.WearOperationsPanel
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.LocalWearToast
import org.bakasu.bakasu.ui.wear.component.WearDescriptionText
import org.bakasu.bakasu.ui.wear.component.WearDialogIcon
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearInfoCard
import org.bakasu.bakasu.ui.wear.component.WearInfoRow
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearNoticeDialog
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearRefreshItem
import org.bakasu.bakasu.ui.wear.component.WearSubNavigation
import org.bakasu.bakasu.ui.wear.component.WearSwipeToDelete
import org.bakasu.bakasu.ui.wear.component.WearTextInputPage
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.rememberWearNavigator
import org.bakasu.bakasu.ui.wear.titleResource
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

private fun kstatLabel(type: SusKstatType): Int = when (type) {
    SusKstatType.Normal -> R.string.susfs_kstat_subtype_normal
    SusKstatType.FullClone -> R.string.susfs_kstat_subtype_full_clone
    SusKstatType.Statically -> R.string.susfs_kstat_subtype_statically
}

private fun uidLabel(scheme: UidScheme): Int = when (scheme) {
    UidScheme.NonApp -> R.string.susfs_uid_scheme_non_app
    UidScheme.RootExceptSu -> R.string.susfs_uid_scheme_root_except_su
    UidScheme.NonSu -> R.string.susfs_uid_scheme_non_su
    UidScheme.UnmountedApp -> R.string.susfs_uid_scheme_unmounted_app
    UidScheme.Unmounted -> R.string.susfs_uid_scheme_unmounted
}

@Composable
internal fun WearSuSFSEntriesPage(
    section: WearSuSFSSection,
    config: SuSFSConfig,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit,
    onSelect: (String) -> Unit,
    isRefreshing: Boolean = false,
) {
    val entries = when (section) {
        WearSuSFSSection.Path -> config.sus_path.map {
            it.path to stringResource(
                if (it.is_loop) {
                    R.string.susfs_path_is_loop
                } else {
                    R.string.susfs_path_is_not_loop
                },
            )
        }

        WearSuSFSSection.Kstat -> config.sus_kstat.map { it.path to stringResource(kstatLabel(it.spoof_type)) }

        WearSuSFSSection.Redirect -> config.open_redirect.map {
            it.target_path to stringResource(
                R.string.susfs_redirect_entry_description,
                it.redirected_path,
                stringResource(uidLabel(it.uid_scheme)),
            )
        }

        WearSuSFSSection.Map -> config.sus_map.map { it to null }

        else -> emptyList()
    }
    val mapWarning = rememberCustomDialog { dismiss ->
        WearNoticeDialog(
            visible = true,
            onDismissRequest = dismiss,
            icon = { WearDialogIcon(Icons.Rounded.Warning) },
            title = { Text(stringResource(WearR.string.wear_susfs_map_warning_title)) },
            text = { Text(stringResource(R.string.sus_maps_warning)) },
            confirmLabel = stringResource(R.string.confirm),
        )
    }
    WearList(
        isLoading = busy,
        isRefreshing = isRefreshing,
        isBusy = busy || isRefreshing,
        onBack = onBack,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = true,
        panelLabel = stringResource(WearR.string.wear_operations),
    ) { spec ->
        item { WearPageHeader(spec, stringResource(section.title)) }
        if (section == WearSuSFSSection.Map) {
            item {
                WearRefreshItem(
                    spec,
                    Modifier.padding(bottom = WearSuSFSWarningBottomPadding)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                ) {
                    WearSettingsJumpPageWidget(
                        spec,
                        stringResource(WearR.string.wear_susfs_map_warning_title),
                        mapWarning::show,
                        icon = Icons.Rounded.Warning,
                        description = stringResource(WearR.string.wear_tap_to_view),
                        transformed = false,
                        transformSurface = true,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer,
                            iconColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    )
                }
            }
        }
        LazySegmentedColumn(entries.sortedBy { it.first }, { it.first }) { (path, summary) ->
            WearSettingsJumpPageWidget(spec, path, { onSelect(path) }, icon = section.icon, description = summary)
        }
        if (entries.isEmpty()) {
            item {
                WearEmptyState(
                    spec,
                    section.icon,
                    stringResource(R.string.susfs_entry_no_entries),
                    hint = stringResource(WearR.string.wear_susfs_empty_entries_hint),
                )
            }
        }
        section.description?.paragraphs?.forEach { paragraph ->
            item(key = paragraph) { WearDescriptionText(spec, stringResource(paragraph)) }
        }
    }
}

@Composable
internal fun WearSuSFSDetailPage(
    section: WearSuSFSSection,
    config: SuSFSConfig,
    path: String,
    busy: Boolean,
    onBack: () -> Unit,
    onCommand: (WearSuSFSCommand) -> Unit,
) {
    val remove = rememberWearConfirmDialog(
        stringResource(R.string.delete),
        stringResource(WearR.string.wear_susfs_delete_confirm),
        destructive = true,
        subject = path,
    ) {
        onCommand { reply ->
            when (section) {
                WearSuSFSSection.Path -> SuSFSUiAction.RemoveSusPath(path, reply)
                WearSuSFSSection.Kstat -> SuSFSUiAction.RemoveSusKstat(path, reply)
                WearSuSFSSection.Redirect -> SuSFSUiAction.RemoveOpenRedirect(path, reply)
                else -> SuSFSUiAction.RemoveSusMap(path, reply)
            }
        }
    }
    val kstat = config.sus_kstat.firstOrNull { it.path == path }
    val redirect = config.open_redirect.firstOrNull { it.target_path == path }
    val pathEntry = config.sus_path.firstOrNull { it.path == path }
    val typeSummary = when (section) {
        WearSuSFSSection.Path -> if (pathEntry == null) {
            ""
        } else {
            stringResource(if (pathEntry.is_loop) R.string.susfs_path_is_loop else R.string.susfs_path_is_not_loop)
        }

        WearSuSFSSection.Kstat -> if (kstat == null) "" else stringResource(kstatLabel(kstat.spoof_type))

        else -> ""
    }
    val listState = rememberTransformingLazyColumnState()
    WearList(
        isLoading = busy,
        isBusy = busy,
        onBack = onBack,
        listState = listState,
    ) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.susfs_entry_detail)) }
        item(key = path) {
            WearSwipeToDelete(
                spec,
                scrolling = listState.isScrollInProgress,
                deleteLabel = stringResource(R.string.delete),
                onDelete = remove::show,
            ) {
                WearInfoCard(spec, transformed = false, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                    WearInfoRow(section.icon, path, typeSummary)
                }
            }
        }
        if (section == WearSuSFSSection.Redirect && redirect != null) {
            item {
                WearInfoCard(spec, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                    WearInfoRow(Icons.Rounded.AltRoute, stringResource(R.string.susfs_redirect_redirected_path), redirect.redirected_path)
                }
            }
        }
        when (section) {
            WearSuSFSSection.Path -> Unit

            WearSuSFSSection.Kstat -> kstat?.let { entry ->
                entry.statically?.let { values ->
                    SegmentedColumn(values.wearValues(), { it.first }) { (label, value) ->
                        WearInfoCard(spec, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                            WearInfoRow(Icons.Rounded.Storage, stringResource(label), value?.toString() ?: stringResource(R.string.susfs_value_default))
                        }
                    }
                }
            }

            WearSuSFSSection.Redirect -> redirect?.let { entry ->
                item {
                    WearInfoCard(spec, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                        WearInfoRow(Icons.Rounded.Security, stringResource(R.string.susfs_redirect_uid_scheme), stringResource(uidLabel(entry.uid_scheme)))
                    }
                }
            }

            else -> Unit
        }
    }
}

@Composable
internal fun WearSuSFSAddPage(
    section: WearSuSFSSection,
    busy: Boolean,
    onBack: () -> Unit,
    onCommand: (List<WearSuSFSCommand>) -> Unit,
) {
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.SuSFSAdd(section.name))
    var path by rememberSaveable { mutableStateOf("") }
    var redirected by rememberSaveable { mutableStateOf("") }
    var subtype by rememberSaveable { mutableStateOf(SusKstatType.Normal.name) }
    var loop by rememberSaveable { mutableStateOf(false) }
    var uid by rememberSaveable { mutableStateOf(UidScheme.NonApp.name) }
    var staticValues by rememberSaveable { mutableStateOf(List(12) { "" }) }
    var readingFile by remember { mutableStateOf(false) }
    val toast = LocalWearToast.current
    val scope = rememberCoroutineScope()
    val readFailed = stringResource(R.string.susfs_entry_import_file_failed)
    val notText = stringResource(R.string.susfs_entry_import_file_not_text)
    val context = LocalContext.current
    val resources = LocalResources.current
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        readingFile = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        checkNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                            stream.readBytes().decodeToString(throwOnInvalidSequence = true)
                        }
                    }
                }.onSuccess { path = it }
                    .onFailure { toast.show(if (it is CharacterCodingException) "$readFailed\n$notText" else readFailed) }
            } finally {
                readingFile = false
            }
        }
    }
    val type = SusKstatType.valueOf(subtype)
    WearSubNavigation(
        navigator,
        operationsFor = { it.suSFSOperations() },
        operationsContent = { operations, close, closing ->
            WearOperationsPanel(
                page = operations.page,
                susfsSection = operations.susfsSection,
                onBack = close,
                onClosing = closing,
                onOpen = navigator::open,
                isBusy = busy || readingFile,
                onImportEntries = {
                    runCatching { importLauncher.launch(arrayOf("*/*")) }.onFailure { toast.show(readFailed) }
                },
            )
        },
    ) { route ->
        if (route is WearRoute.SuSFSEntryField) {
            val shownField = route.index
            WearTextInputPage(
                stringResource(
                    when (shownField) {
                        0 -> R.string.susfs_entry_path_label
                        1 -> R.string.susfs_redirect_redirected_path
                        else -> WearSuSFSKstatFields[shownField - 2]
                    },
                ),
                when (shownField) {
                    0 -> path
                    1 -> redirected
                    else -> staticValues[shownField - 2]
                },
                multiline = shownField == 0 && section != WearSuSFSSection.Redirect,
            ) {
                when (shownField) {
                    0 -> path = it.trim()
                    1 -> redirected = it.trim()
                    else -> staticValues = staticValues.toMutableList().also { values -> values[shownField - 2] = it.trim() }
                }
                navigator.back()
            }
        } else if (route is WearRoute.SuSFSEntryChoice) {
            val shownChoice = route.choice
            val choices = when (shownChoice) {
                "uid" -> UidScheme.entries.map { it.name to stringResource(uidLabel(it)) }

                "path" -> listOf(
                    "normal" to stringResource(R.string.susfs_path_subtype_path),
                    "loop" to stringResource(R.string.susfs_path_subtype_loop),
                )

                else -> SusKstatType.entries.map { it.name to stringResource(kstatLabel(it)) }
            }
            WearChoicePage(
                stringResource(if (shownChoice == "uid") R.string.susfs_redirect_uid_scheme else R.string.susfs_entry_select_subtype),
                choices,
                when (shownChoice) {
                    "uid" -> uid
                    "path" -> if (loop) "loop" else "normal"
                    else -> subtype
                },
                onBack = { navigator.back() },
                icon = { if (shownChoice == "uid") Icons.Rounded.Security else section.icon },
            ) {
                when (shownChoice) {
                    "uid" -> uid = it
                    "path" -> loop = it == "loop"
                    else -> subtype = it
                }
                navigator.back()
            }
        } else {
            val default = stringResource(R.string.susfs_value_default)
            val saveEntries = {
                when (val input = parseWearSuSFSInput(section, path, redirected, type, staticValues)) {
                    is WearSuSFSInput.Invalid -> toast.show(resources.getString(input.message, resources.getString(input.field)))

                    is WearSuSFSInput.Valid -> onCommand(
                        input.paths.map { entry ->
                            { reply ->
                                when (section) {
                                    WearSuSFSSection.Path -> SuSFSUiAction.AddSusPath(entry, loop, reply)

                                    WearSuSFSSection.Kstat -> SuSFSUiAction.AddSusKstat(
                                        entry,
                                        SusKstatOperation.valueOf(subtype),
                                        input.statically,
                                        reply,
                                    )

                                    WearSuSFSSection.Redirect -> SuSFSUiAction.AddOpenRedirect(entry, redirected, UidScheme.valueOf(uid), reply)

                                    else -> SuSFSUiAction.AddSusMap(entry, reply)
                                }
                            }
                        },
                    )
                }
            }
            val operations = WearRoute.SuSFSAdd(section.name).suSFSOperations()
            WearList(
                isLoading = busy || readingFile,
                isBusy = busy || readingFile,
                onBack = onBack,
                onOpenPanel = operations?.let { { navigator.open(it) } },
                hasOperationsPanel = operations != null,
                panelLabel = stringResource(WearR.string.wear_operations),
                confirmLabel = stringResource(WearR.string.wear_susfs_apply_save),
                confirmIcon = Icons.Rounded.Save,
                confirmEnabled = !busy && !readingFile,
                onConfirm = saveEntries,
            ) { spec ->
                item { WearPageHeader(spec, stringResource(route.titleResource(R.string.home))) }
                item {
                    WearSettingsJumpPageWidget(
                        spec,
                        stringResource(R.string.susfs_entry_path_label),
                        { navigator.open(WearRoute.SuSFSEntryField(0)) },
                        icon = Icons.Rounded.Folder,
                        description = path.ifBlank { default },
                    )
                }
                if (section == WearSuSFSSection.Path || section == WearSuSFSSection.Kstat) {
                    item {
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.susfs_entry_select_subtype),
                            {
                                navigator.open(WearRoute.SuSFSEntryChoice(if (section == WearSuSFSSection.Path) "path" else "kstat"))
                            },
                            icon = Icons.Rounded.Tune,
                            description = stringResource(
                                if (section == WearSuSFSSection.Kstat) {
                                    kstatLabel(type)
                                } else if (loop) {
                                    R.string.susfs_path_subtype_loop
                                } else {
                                    R.string.susfs_path_subtype_path
                                },
                            ),
                        )
                    }
                }
                if (section == WearSuSFSSection.Redirect) {
                    item {
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.susfs_redirect_redirected_path),
                            { navigator.open(WearRoute.SuSFSEntryField(1)) },
                            icon = Icons.Rounded.AltRoute,
                            description = redirected.ifBlank { default },
                        )
                    }
                    item {
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.susfs_redirect_uid_scheme),
                            { navigator.open(WearRoute.SuSFSEntryChoice("uid")) },
                            icon = Icons.Rounded.Security,
                            description = stringResource(uidLabel(UidScheme.valueOf(uid))),
                        )
                    }
                }
                if (section == WearSuSFSSection.Kstat && type == SusKstatType.Statically) {
                    item { WearDescriptionText(spec, stringResource(R.string.susfs_kstat_statically_fields)) }
                    SegmentedColumn(WearSuSFSKstatFields.withIndex().toList(), { it.value }) { (index, label) ->
                        WearSettingsJumpPageWidget(
                            spec,
                            stringResource(label),
                            { navigator.open(WearRoute.SuSFSEntryField(index + 2)) },
                            icon = Icons.Rounded.Storage,
                            description = staticValues[index].ifBlank { default },
                        )
                    }
                }
            }
        }
    }
}
