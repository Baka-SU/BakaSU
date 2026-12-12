package org.bakasu.bakasu.ui.wear.screen.logs

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.CompactButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.SulogEntry
import org.bakasu.bakasu.domain.model.SulogEventFilter
import org.bakasu.bakasu.domain.model.toSulogDisplayName
import org.bakasu.bakasu.ui.screen.sulogEntryDescription
import org.bakasu.bakasu.ui.screen.sulogEntryDetailText
import org.bakasu.bakasu.ui.screen.sulogEntryStatus
import org.bakasu.bakasu.ui.screen.sulogEntrySummaryTags
import org.bakasu.bakasu.ui.screen.sulogEntryTitle
import org.bakasu.bakasu.ui.screen.sulogFilterLabel
import org.bakasu.bakasu.ui.viewmodel.SulogLoading
import org.bakasu.bakasu.ui.viewmodel.SulogUiState
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearBadge
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearErrorDialog
import org.bakasu.bakasu.ui.wear.component.WearInfoCard
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearRefreshItem
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.WearSwipeToDelete
import org.bakasu.bakasu.ui.wear.component.isAtWearListStart
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

internal fun SulogUiState.isWearLogsBusy(loading: SulogLoading): Boolean = isEnabling || loading == SulogLoading.OPERATION

@Composable
internal fun WearLogsPage(
    state: SulogUiState,
    onBack: () -> Unit,
    onEnable: () -> Unit,
    onOpenPanel: (() -> Unit)? = null,
    onEntry: (SulogEntry) -> Unit,
    error: String? = null,
    hasOperationsPanel: Boolean = false,
    onEditSearch: (() -> Unit)? = null,
    loading: SulogLoading = SulogLoading.NONE,
) {
    val pageLoading = state.isLoading || state.isEnabling || loading == SulogLoading.PAGE || loading == SulogLoading.OPERATION
    val refreshing = loading == SulogLoading.REFRESH && !pageLoading
    val statusMessage = when (state.sulogStatus) {
        "unsupported" -> R.string.sulog_unsupported_title
        "managed" -> R.string.feature_status_managed_summary
        "forced" -> R.string.feature_status_forced_summary
        else -> null
    }
    val failures = listOfNotNull(error, state.errorMessage).filter { it.isNotBlank() }.distinct()
    WearErrorDialog(failures.takeIf { it.isNotEmpty() && !pageLoading && !refreshing }?.joinToString("\n"))
    val entryKeys = remember(state.visibleEntries, state.selectedFilePath) {
        val occurrences = mutableMapOf<String, Int>()
        state.visibleEntries.map { entry ->
            val occurrence = occurrences.getOrDefault(entry.rawLine, 0)
            occurrences[entry.rawLine] = occurrence + 1
            "${state.selectedFilePath}:${entry.rawLine}:$occurrence"
        }
    }
    val listState = rememberTransformingLazyColumnState()
    val previousEntries = remember(state.selectedFilePath, state.searchText, state.selectedFilters) { mutableStateOf(state.visibleEntries) }
    // Capture the old layout before replacing stable-keyed entries, including equal-length trims.
    val followTop = previousEntries.value != state.visibleEntries && !pageLoading &&
        !listState.isScrollInProgress && listState.isAtWearListStart(with(LocalDensity.current) { 2.dp.roundToPx() })
    SideEffect {
        if (followTop) listState.requestScrollToItem(0)
        previousEntries.value = state.visibleEntries
    }
    // Every visit and log operation loads the page; only an explicit refresh keeps the list.
    WearList(
        pageTitle = stringResource(if (onEditSearch != null) R.string.sulog_search_placeholder else R.string.sulog),
        listState = listState,
        isLoading = pageLoading && onEditSearch == null,
        isBusy = state.isWearLogsBusy(loading),
        isRefreshing = refreshing || pageLoading && onEditSearch != null,
        onBack = onBack,
        onOpenPanel = onOpenPanel,
        panelLabel = stringResource(WearR.string.wear_operations),
        hasOperationsPanel = hasOperationsPanel,
    ) { spec ->
        if (onEditSearch != null) {
            item {
                WearActionButton(
                    spec,
                    Icons.Rounded.Search,
                    state.searchText,
                    onEditSearch,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
        if (pageLoading) return@WearList
        if (statusMessage != null) {
            item {
                WearInfoCard(spec, containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Rounded.Warning,
                            null,
                            Modifier.size(ButtonDefaults.IconSize),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            stringResource(statusMessage),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
        if (state.sulogStatus == "supported" && !state.isSulogEnabled) {
            item {
                WearInfoCard(
                    spec,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = (ButtonDefaults.Height - CompactButtonDefaults.Height) / 2),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.sulog_disabled_title),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        CompactButton(
                            onClick = onEnable,
                            label = { WearAutoMarqueeText(stringResource(R.string.sulog_enable_action)) },
                            enabled = !state.isLoading && !state.isEnabling,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        )
                    }
                }
            }
        }
        if (state.visibleEntries.isNotEmpty() || failures.isEmpty()) {
            if (state.visibleEntries.isEmpty()) {
                item {
                    if (state.searchText.isNotBlank()) {
                        WearEmptyState(spec, Icons.Rounded.SearchOff, stringResource(R.string.search_no_any_match))
                    } else {
                        WearEmptyState(spec, Icons.Rounded.Article, stringResource(WearR.string.wear_no_logs))
                    }
                }
            }
            itemsIndexed(state.visibleEntries, key = { index, _ -> entryKeys[index] }) { _, entry ->
                val tags = sulogEntrySummaryTags(entry) + listOfNotNull(sulogEntryStatus(entry))
                val description = sulogEntryDescription(entry)?.takeIf { it.isNotBlank() }
                val timestamp = entry.timestampText?.takeIf { it.isNotBlank() }
                WearRefreshItem(spec) {
                    TitleCard(
                        onClick = { onEntry(entry) },
                        title = { Text(sulogEntryTitle(entry), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        transformation = SurfaceTransformation(spec),
                        subtitle = tags.takeIf { it.isNotEmpty() }?.let { labels ->
                            {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    labels.forEach { label ->
                                        WearBadge(label, containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                            }
                        },
                        content = if (description != null || timestamp != null) {
                            {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    description?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    timestamp?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodyExtraSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun WearLogEntryPage(entry: SulogEntry?, onBack: () -> Unit) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    WearList(onBack = onBack) { spec ->
        if (entry == null) {
            item { WearEmptyState(spec, Icons.Rounded.Article, stringResource(WearR.string.wear_no_logs)) }
            return@WearList
        }
        val details = sulogEntryDetailText(entry)
        item { WearPageHeader(spec, sulogEntryTitle(entry)) }
        item {
            val label = stringResource(android.R.string.copy)
            val copy = { clipboard?.setPrimaryClip(ClipData.newPlainText(label, details.text)) }
            WearInfoCard(
                spec,
                modifier = Modifier.pointerInput(details) {
                    detectTapGestures(onLongPress = { copy() })
                }.semantics {
                    onLongClick(label) {
                        copy()
                        true
                    }
                },
            ) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

/** File selection and deletion target each date row independently. */
@Composable
internal fun WearLogOptionsPage(
    state: SulogUiState,
    onBack: () -> Unit,
    onSelectFile: (String) -> Unit,
    onToggleFilter: (SulogEventFilter) -> Unit,
    onClean: (String) -> Unit,
    loading: SulogLoading = SulogLoading.NONE,
) {
    var pendingPath by remember { mutableStateOf<String?>(null) }
    val listState = rememberTransformingLazyColumnState()
    val deleteLabel = stringResource(R.string.delete)
    val cleanDialog = rememberWearConfirmDialog(
        stringResource(R.string.sulog_clean_title),
        stringResource(R.string.confirm_delete),
        destructive = true,
        subject = state.files.firstOrNull { it.path == pendingPath }?.name?.toSulogDisplayName(),
        onConfirm = { pendingPath?.let(onClean) },
    )
    val selectedPath = state.currentFile?.path
    WearList(isLoading = loading == SulogLoading.OPERATION || loading == SulogLoading.PAGE, onBack = onBack, listState = listState) { spec ->
        item { WearPageHeader(spec, stringResource(R.string.sulog_filter_title)) }
        SegmentedColumn(SulogEventFilter.entries, { "filter-$it" }) { filter ->
            WearSettingsSwitchWidget(
                spec,
                sulogFilterLabel(filter),
                filter in state.selectedFilters,
                { onToggleFilter(filter) },
                icon = Icons.Rounded.FilterAlt,
            )
        }
        if (state.files.isNotEmpty()) {
            item { WearSectionHeader(spec, stringResource(R.string.sulog_log_files)) }
            LazySegmentedColumn(state.files, { it.path }) { file ->
                WearSwipeToDelete(spec, listState.isScrollInProgress, deleteLabel, {
                    pendingPath = file.path
                    cleanDialog.show()
                }) {
                    RadioButton(
                        selected = file.path == selectedPath,
                        onSelect = { onSelectFile(file.path) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { WearAutoMarqueeText(file.name.toSulogDisplayName()) },
                    )
                }
            }
        }
    }
}
