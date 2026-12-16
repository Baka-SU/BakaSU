package org.bakasu.bakasu.ui.wear.screen.susfs

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Delete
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
import org.bakasu.bakasu.domain.model.fieldValues
import org.bakasu.bakasu.domain.model.parseStaticKstat
import org.bakasu.bakasu.domain.model.suSFSKstatFields
import org.bakasu.bakasu.domain.model.toImportedEntryLines
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.viewmodel.SuSFSCommandReply
import org.bakasu.bakasu.ui.viewmodel.SuSFSUiAction
import org.bakasu.bakasu.ui.viewmodel.SusKstatOperation
import org.bakasu.bakasu.ui.wear.OperationsPanel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.DescriptionText
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.ModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.NoticeDialog
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.RefreshItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR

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
fun SuSFSEntriesPage(
    section: SuSFSSection,
    config: SuSFSConfig,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit,
    onSelect: (String) -> Unit,
    isRefreshing: Boolean = false,
) {
    val entries = when (section) {
        SuSFSSection.Path -> config.sus_path.map {
            it.path to stringResource(
                if (it.is_loop) {
                    R.string.susfs_path_is_loop
                } else {
                    R.string.susfs_path_is_not_loop
                },
            )
        }

        SuSFSSection.Kstat -> config.sus_kstat.map { it.path to stringResource(kstatLabel(it.spoof_type)) }

        SuSFSSection.Redirect -> config.open_redirect.map {
            it.target_path to stringResource(
                R.string.susfs_redirect_entry_description,
                it.redirected_path,
                stringResource(uidLabel(it.uid_scheme)),
            )
        }

        SuSFSSection.Map -> config.sus_map.map { it to null }

        else -> emptyList()
    }
    val sortedEntries = remember(entries) { entries.sortedBy { it.first } }
    val mapWarning = rememberCustomDialog { dismiss ->
        NoticeDialog(
            visible = true,
            onDismissRequest = dismiss,
            icon = { DialogIcon(Icons.Rounded.Warning) },
            title = { Text(stringResource(AppR.string.wear_susfs_map_warning_title)) },
            text = { Text(stringResource(R.string.sus_maps_warning)) },
            confirmLabel = stringResource(R.string.confirm),
        )
    }
    ScreenList(
        isLoading = busy,
        isRefreshing = isRefreshing,
        isBusy = busy || isRefreshing,
        onBack = onBack,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = true,
        panelLabel = stringResource(AppR.string.wear_operations),
    ) { spec ->
        item { PageHeader(spec, stringResource(section.title)) }
        if (section == SuSFSSection.Map) {
            item {
                RefreshItem(
                    spec,
                    Modifier.padding(bottom = 8.dp)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                ) {
                    SettingsJumpPageWidget(
                        spec,
                        stringResource(AppR.string.wear_susfs_map_warning_title),
                        mapWarning::show,
                        icon = Icons.Rounded.Warning,
                        description = stringResource(AppR.string.wear_tap_to_view),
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
        lazySegmentedColumn(sortedEntries, { it.first }) { (path, summary) ->
            SettingsJumpPageWidget(spec, path, { onSelect(path) }, icon = section.icon, description = summary)
        }
        if (entries.isEmpty()) {
            item {
                EmptyState(
                    spec,
                    section.icon,
                    stringResource(R.string.susfs_entry_no_entries),
                    hint = stringResource(AppR.string.wear_susfs_empty_entries_hint),
                )
            }
        }
        section.description?.paragraphs?.forEach { paragraph ->
            item(key = paragraph) { DescriptionText(spec, stringResource(paragraph)) }
        }
    }
}

@Composable
fun SuSFSDetailPage(
    section: SuSFSSection,
    config: SuSFSConfig,
    path: String,
    busy: Boolean,
    onBack: () -> Unit,
    onCommand: ((SuSFSCommandReply) -> SuSFSUiAction) -> Unit,
) {
    val remove = rememberConfirmDialog(
        stringResource(R.string.delete),
        stringResource(AppR.string.wear_susfs_delete_confirm),
        destructive = true,
        subject = path,
    ) {
        onCommand { reply ->
            when (section) {
                SuSFSSection.Path -> SuSFSUiAction.RemoveSusPath(path, reply)
                SuSFSSection.Kstat -> SuSFSUiAction.RemoveSusKstat(path, reply)
                SuSFSSection.Redirect -> SuSFSUiAction.RemoveOpenRedirect(path, reply)
                else -> SuSFSUiAction.RemoveSusMap(path, reply)
            }
        }
    }
    val kstat = config.sus_kstat.firstOrNull { it.path == path }
    val redirect = config.open_redirect.firstOrNull { it.target_path == path }
    val pathEntry = config.sus_path.firstOrNull { it.path == path }
    val typeSummary = when (section) {
        SuSFSSection.Path -> if (pathEntry == null) {
            ""
        } else {
            stringResource(if (pathEntry.is_loop) R.string.susfs_path_is_loop else R.string.susfs_path_is_not_loop)
        }

        SuSFSSection.Kstat -> if (kstat == null) "" else stringResource(kstatLabel(kstat.spoof_type))

        else -> ""
    }
    val listState = rememberTransformingLazyColumnState()
    ScreenList(
        isLoading = busy,
        isBusy = busy,
        onBack = onBack,
        listState = listState,
    ) { spec ->
        item { PageHeader(spec, stringResource(R.string.susfs_entry_detail)) }
        item(key = path) {
            ModuleSwipeActions(
                spec,
                scrolling = listState.isScrollInProgress,
                primary = IconAction(
                    Icons.Rounded.Delete,
                    label = stringResource(R.string.delete),
                    onClick = { remove.show() },
                    destructive = true,
                ),
                content = {
                    InfoCard(
                        spec,
                        transformed = false,
                        contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp),
                    ) {
                        InfoRow(section.icon, path, typeSummary)
                    }
                },
            )
        }
        if (section == SuSFSSection.Redirect && redirect != null) {
            item {
                InfoCard(spec, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                    InfoRow(Icons.AutoMirrored.Rounded.AltRoute, stringResource(R.string.susfs_redirect_redirected_path), redirect.redirected_path)
                }
            }
        }
        when (section) {
            SuSFSSection.Path -> Unit

            SuSFSSection.Kstat -> kstat?.let { entry ->
                entry.statically?.let { values ->
                    lazySegmentedColumn(values.fieldValues(), { it.first }) { (label, value) ->
                        InfoCard(spec, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                            InfoRow(Icons.Rounded.Storage, stringResource(label), value?.toString() ?: stringResource(R.string.susfs_value_default))
                        }
                    }
                }
            }

            SuSFSSection.Redirect -> redirect?.let { entry ->
                item {
                    InfoCard(spec, contentPadding = PaddingValues(horizontal = ButtonDefaults.ButtonHorizontalPadding, vertical = 10.dp)) {
                        InfoRow(Icons.Rounded.Security, stringResource(R.string.susfs_redirect_uid_scheme), stringResource(uidLabel(entry.uid_scheme)))
                    }
                }
            }

            else -> Unit
        }
    }
}

@Composable
fun SuSFSAddPage(
    section: SuSFSSection,
    busy: Boolean,
    onBack: () -> Unit,
    onCommand: (List<(SuSFSCommandReply) -> SuSFSUiAction>) -> Unit,
) {
    val navigator = rememberNavigator(onExit = onBack, initialRoute = Route.SuSFSAdd(section.name))
    var path by rememberSaveable { mutableStateOf("") }
    var redirected by rememberSaveable { mutableStateOf("") }
    var subtype by rememberSaveable { mutableStateOf(SusKstatType.Normal.name) }
    var loop by rememberSaveable { mutableStateOf(false) }
    var uid by rememberSaveable { mutableStateOf(UidScheme.NonApp.name) }
    var staticValues by rememberSaveable { mutableStateOf(List(suSFSKstatFields.size) { "" }) }
    var readingFile by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val readFailed = stringResource(R.string.susfs_entry_import_file_failed)
    val notText = stringResource(R.string.susfs_entry_import_file_not_text)
    val context = LocalContext.current
    val importLauncher = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberDocumentLauncher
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
                    .onFailure {
                        makeText(
                            context,
                            if (it is CharacterCodingException) "$readFailed\n$notText" else readFailed,
                            LENGTH_SHORT,
                        ).show()
                    }
            } finally {
                readingFile = false
            }
        }
    }
    val type = SusKstatType.valueOf(subtype)
    SubNavigation(
        navigator,
        operationsFor = { it.susfsOperations() },
        operationsContent = { operations, close, closing ->
            OperationsPanel(
                page = operations.page,
                susfsSection = operations.susfsSection,
                onBack = close,
                onClosing = closing,
                onOpen = navigator::open,
                isBusy = busy || readingFile,
                onImportEntries = {
                    runCatching { importLauncher(arrayOf("*/*")) }.onFailure {
                        makeText(context, readFailed, LENGTH_SHORT).show()
                    }
                },
            )
        },
    ) { route ->
        if (route is Route.SuSFSEntryChoice) {
            val shownChoice = route.choice
            val choices = when (shownChoice) {
                "uid" -> UidScheme.entries.map { it.name to stringResource(uidLabel(it)) }

                "path" -> listOf(
                    "normal" to stringResource(R.string.susfs_path_subtype_path),
                    "loop" to stringResource(R.string.susfs_path_subtype_loop),
                )

                else -> SusKstatType.entries.map { it.name to stringResource(kstatLabel(it)) }
            }
            ChoicePage(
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
            val paths = remember(section, path, redirected) {
                when (section) {
                    SuSFSSection.Redirect -> listOfNotNull(path.trim().takeIf { it.isNotEmpty() && redirected.isNotBlank() })
                    else -> path.toImportedEntryLines()
                }
            }
            val saveEntries = {
                val values = if (section == SuSFSSection.Kstat && type == SusKstatType.Statically) parseStaticKstat(staticValues) else null
                onCommand(
                    paths.map { entry ->
                        { reply ->
                            when (section) {
                                SuSFSSection.Path -> SuSFSUiAction.AddSusPath(entry, loop, reply)
                                SuSFSSection.Kstat -> SuSFSUiAction.AddSusKstat(entry, SusKstatOperation.valueOf(subtype), values, reply)
                                SuSFSSection.Redirect -> SuSFSUiAction.AddOpenRedirect(entry, redirected.trim(), UidScheme.valueOf(uid), reply)
                                else -> SuSFSUiAction.AddSusMap(entry, reply)
                            }
                        }
                    },
                )
            }
            val operations = Route.SuSFSAdd(section.name).susfsOperations()
            ScreenList(
                isLoading = busy || readingFile,
                isBusy = busy || readingFile,
                onBack = onBack,
                onOpenPanel = operations?.let { { navigator.open(it) } },
                hasOperationsPanel = operations != null,
                panelLabel = stringResource(AppR.string.wear_operations),
                confirmLabel = stringResource(AppR.string.wear_susfs_apply_save),
                confirmIcon = Icons.Rounded.Save,
                confirmEnabled = !busy && !readingFile && paths.isNotEmpty(),
                onConfirm = saveEntries,
            ) { spec ->
                item { PageHeader(spec, stringResource(route.titleResource)) }
                item {
                    SettingsTextFieldWidget(
                        spec,
                        stringResource(R.string.susfs_entry_path_label),
                        path,
                        { path = it },
                        icon = Icons.Rounded.Folder,
                        multiline = section != SuSFSSection.Redirect,
                        placeholder = default,
                    )
                }
                if (section == SuSFSSection.Path || section == SuSFSSection.Kstat) {
                    item {
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.susfs_entry_select_subtype),
                            {
                                navigator.open(Route.SuSFSEntryChoice(if (section == SuSFSSection.Path) "path" else "kstat"))
                            },
                            icon = Icons.Rounded.Tune,
                            description = stringResource(
                                if (section == SuSFSSection.Kstat) {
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
                if (section == SuSFSSection.Redirect) {
                    item {
                        SettingsTextFieldWidget(
                            spec,
                            stringResource(R.string.susfs_redirect_redirected_path),
                            redirected,
                            { redirected = it },
                            icon = Icons.AutoMirrored.Rounded.AltRoute,
                            placeholder = default,
                        )
                    }
                    item {
                        SettingsJumpPageWidget(
                            spec,
                            stringResource(R.string.susfs_redirect_uid_scheme),
                            { navigator.open(Route.SuSFSEntryChoice("uid")) },
                            icon = Icons.Rounded.Security,
                            description = stringResource(uidLabel(UidScheme.valueOf(uid))),
                        )
                    }
                }
                if (section == SuSFSSection.Kstat && type == SusKstatType.Statically) {
                    item { DescriptionText(spec, stringResource(R.string.susfs_kstat_statically_fields)) }
                    lazySegmentedColumn(suSFSKstatFields.withIndex().toList(), { it.value }) { (index, label) ->
                        SettingsTextFieldWidget(
                            spec,
                            stringResource(label),
                            staticValues[index],
                            { staticValues = staticValues.toMutableList().also { values -> values[index] = it } },
                            icon = Icons.Rounded.Storage,
                            placeholder = default,
                        )
                    }
                }
            }
        }
    }
}
