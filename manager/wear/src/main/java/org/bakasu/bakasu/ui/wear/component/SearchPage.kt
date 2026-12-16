package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.SearchViewModel
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun SearchPage(
    title: String,
    historyScope: String,
    initialQuery: String,
    onBack: () -> Unit,
    onAdvanced: (() -> Unit)? = null,
    onSearch: (String) -> Unit,
) {
    val viewModel = koinViewModel<SearchViewModel>(key = "wear-search:$historyScope", parameters = { parametersOf(historyScope) })
    val history by viewModel.history.collectAsStateWithLifecycle()
    val listState = rememberTransformingLazyColumnState()
    val query = rememberSaveable(historyScope, saver = TextFieldState.Saver) { TextFieldState(initialQuery) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun submit(value: String) {
        if (value.isBlank()) return
        viewModel.record(value)
        keyboard?.hide()
        focusManager.clearFocus()
        onSearch(value.trim())
    }
    Box(Modifier.imePadding()) {
        ScreenList(onBack = onBack, listState = listState) { spec ->
            item { PageHeader(spec, title) }
            item {
                ScaledItem(transformationSpec = spec, content = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            state = query,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = { submit(query.text.toString()) },
                            modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.Height)
                                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
                                .padding(12.dp).semantics { contentDescription = title },
                            decorator = { field ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (query.text.isEmpty()) Text(stringResource(AppR.string.wear_search_input), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    field()
                                }
                            },
                        )
                        FilledTonalIconButton(onClick = { submit(query.text.toString()) }, enabled = query.text.isNotBlank(), modifier = Modifier.size(ButtonDefaults.Height)) {
                            Icon(Icons.Rounded.Search, contentDescription = title)
                        }
                    }
                })
            }
            if (onAdvanced != null) {
                item {
                    ActionButton(
                        transformationSpec = spec,
                        icon = Icons.Rounded.Tune,
                        label = stringResource(AppR.string.wear_search_advanced),
                        onClick = onAdvanced,
                        colors = ButtonDefaults.filledTonalButtonColors(),
                    )
                }
            }
            item {
                SectionHeader(
                    transformationSpec = spec,
                    title = stringResource(AppR.string.wear_search_history),
                )
            }
            if (history.isEmpty()) {
                item {
                    EmptyState(
                        transformationSpec = spec,
                        icon = Icons.Rounded.History,
                        text = stringResource(AppR.string.wear_search_history_empty),
                    )
                }
            }
            history.forEach { previous ->
                item(key = previous) {
                    ModuleSwipeActions(
                        spec,
                        scrolling = listState.isScrollInProgress,
                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                        primary = IconAction(
                            icon = Icons.Rounded.Delete,
                            label = stringResource(R.string.delete),
                            onClick = { viewModel.remove(previous) },
                            destructive = true,
                        ),
                    ) {
                        ActionButton(
                            icon = Icons.Rounded.History,
                            label = previous,
                            onClick = { submit(previous) },
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        )
                    }
                }
            }
        }
    }
}
