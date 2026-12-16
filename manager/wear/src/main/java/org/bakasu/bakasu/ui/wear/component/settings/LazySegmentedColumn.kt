package org.bakasu.bakasu.ui.wear.component.settings

import androidx.compose.runtime.Composable
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope

fun <T> TransformingLazyColumnScope.lazySegmentedColumn(
    entries: List<T>,
    key: (T) -> Any,
    content: @Composable TransformingLazyColumnItemScope.(T) -> Unit,
) {
    items(count = entries.size, key = { key(entries[it]) }) { index -> content(entries[index]) }
}
