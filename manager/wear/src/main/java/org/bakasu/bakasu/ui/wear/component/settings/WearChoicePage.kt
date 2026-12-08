package org.bakasu.bakasu.ui.wear.component.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearIconAction
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.WearRefreshItem
import org.bakasu.bakasu.wear.R as WearR

@Composable
fun WearChoicePage(
    title: String,
    choices: List<Pair<String, String>>,
    selected: String,
    onBack: () -> Unit,
    enabled: Boolean = true,
    icon: ((String) -> ImageVector)? = null,
    isLoading: Boolean = false,
    isRefreshing: Boolean = false,
    onOpenPanel: (() -> Unit)? = null,
    hasOperationsPanel: Boolean = false,
    onConfirm: (() -> Unit)? = null,
    leadingContent: TransformingLazyColumnScope.(TransformationSpec) -> Unit = {},
    extraContent: TransformingLazyColumnScope.(TransformationSpec) -> Unit = {},
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    rowAction: ((String) -> WearIconAction?)? = null,
    onChoose: (String) -> Unit,
) {
    WearList(
        pageTitle = title,
        listState = listState,
        onBack = onBack,
        onConfirm = onConfirm,
        confirmEnabled = enabled,
        isLoading = isLoading,
        isRefreshing = isRefreshing,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = hasOperationsPanel,
        panelLabel = stringResource(WearR.string.wear_operations),
    ) { spec ->
        leadingContent(spec)
        LazySegmentedColumn(choices, { it.first }) { (value, label) ->
            val action = rowAction?.invoke(value)
            if (action != null) {
                WearModuleSwipeActions(spec, listState.isScrollInProgress, primary = action) {
                    RadioButton(
                        selected = value == selected,
                        onSelect = { onChoose(value) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        icon = icon?.let { { Icon(it(value), contentDescription = null) } },
                        label = { WearAutoMarqueeText(label) },
                    )
                }
                return@LazySegmentedColumn
            }
            WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                RadioButton(
                    selected = value == selected,
                    onSelect = { onChoose(value) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    transformation = SurfaceTransformation(spec),
                    icon = icon?.let { { Icon(it(value), contentDescription = null) } },
                    label = { WearAutoMarqueeText(label) },
                )
            }
        }
        extraContent(spec)
    }
}
