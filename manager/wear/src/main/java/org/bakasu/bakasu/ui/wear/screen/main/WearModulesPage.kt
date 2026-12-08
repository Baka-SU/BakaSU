package org.bakasu.bakasu.ui.wear.screen.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Wysiwyg
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import com.materialkolor.hct.Hct
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleActions
import org.bakasu.bakasu.domain.model.ModuleShortcutType
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearBadge
import org.bakasu.bakasu.ui.wear.component.WearCatalogModuleIcon
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearIconAction
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.WearOperationsHintSpace
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearRefreshItem
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.wear.R as WearR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
internal fun WearModulesPage(
    state: ModuleUiState,
    moduleIcons: Map<String, CatalogModule>,
    onModuleClick: (String) -> Unit,
    onOpenPanel: () -> Unit,
    onWebUi: (InstalledModule) -> Unit = {},
    onExecute: (InstalledModule) -> Unit = {},
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    hasOperationsPanel: Boolean = false,
    onAddShortcut: (InstalledModule, ModuleShortcutType) -> Unit,
) {
    val loading = state.isRefreshing && state.moduleList.isEmpty() && state.search.isEmpty()
    Box(Modifier.padding(top = WearOperationsHintSpace).clipToBounds()) {
        WearList(
            pageTitle = stringResource(R.string.module),
            isLoading = loading,
            isRefreshing = state.isRefreshing && !loading,
            backToTop = true,
            listState = listState,
            onOpenPanel = onOpenPanel,
            panelLabel = stringResource(WearR.string.wear_operations),
            hasOperationsPanel = hasOperationsPanel,
        ) { spec ->
            if (state.moduleList.isEmpty()) {
                item {
                    WearEmptyState(spec, Icons.Rounded.Extension, stringResource(R.string.module_empty))
                }
            }
            wearModuleItems(state, spec, listState, moduleIcons, onModuleClick, onWebUi, onExecute, onAddShortcut)
        }
    }
}

internal fun TransformingLazyColumnScope.wearModuleItems(
    state: ModuleUiState,
    spec: TransformationSpec,
    listState: TransformingLazyColumnState,
    moduleIcons: Map<String, CatalogModule>,
    onModuleClick: (String) -> Unit,
    onWebUi: (InstalledModule) -> Unit,
    onExecute: (InstalledModule) -> Unit,
    onAddShortcut: (InstalledModule, ModuleShortcutType) -> Unit,
) {
    items(state.moduleList, key = { it.id }) { module ->
        WearModuleItem(
            spec, module, onModuleClick, listState.isScrollInProgress,
            onWebUi, onExecute, moduleIcons[module.id], onAddShortcut,
            removalPending = module.dirId in state.pendingRemovals,
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.WearModuleItem(
    spec: TransformationSpec,
    module: InstalledModule,
    onModuleClick: (String) -> Unit,
    scrolling: Boolean,
    onWebUi: (InstalledModule) -> Unit,
    onExecute: (InstalledModule) -> Unit,
    artwork: CatalogModule?,
    onAddShortcut: (InstalledModule, ModuleShortcutType) -> Unit,
    removalPending: Boolean,
) {
    val operations = ModuleActions(module, removalPending)
    val actions = buildList {
        if (operations.canOpenWebUi) {
            add(
                WearIconAction(
                    Icons.AutoMirrored.Rounded.Wysiwyg,
                    stringResource(WearR.string.wear_webui),
                    onClick = { onWebUi(module) },
                    onLongClick = { onAddShortcut(module, ModuleShortcutType.WebUI) },
                    onLongClickLabel = stringResource(R.string.module_shortcut_title),
                ),
            )
        }
        if (operations.canExecute) {
            add(
                WearIconAction(
                    Icons.Rounded.PlayArrow,
                    stringResource(R.string.action),
                    onClick = { onExecute(module) },
                    onLongClick = { onAddShortcut(module, ModuleShortcutType.Action) },
                    onLongClickLabel = stringResource(R.string.module_shortcut_title),
                ),
            )
        }
    }
    val button: @Composable () -> Unit = {
        WearSettingsJumpPageWidget(
            spec,
            module.name,
            onClick = { onModuleClick(module.id) },
            largeIcon = true,
            contentPadding = ButtonDefaults.ContentPadding,
            transformed = false,
            // A reveal row owns its transformation; a standalone row owns its own.
            transformSurface = actions.isEmpty(),
            colors = when {
                module.remove -> ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.withoutTint(),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    secondaryContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                operations.active -> ButtonDefaults.filledVariantButtonColors()

                else -> ButtonDefaults.filledTonalButtonColors()
            },
            iconContent = {
                val iconSize = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() + MaterialTheme.typography.labelSmall.lineHeight.toDp() }.coerceAtLeast(ButtonDefaults.LargeIconSize)
                WearCatalogModuleIcon(
                    artwork?.iconUrl?.takeIf { it.isNotBlank() } ?: artwork?.registryMetadata?.iconUrl,
                    artwork?.repositoryUrl?.takeIf { artwork.registryMetadata != null },
                    iconSize,
                    fallbackContainerColor = when {
                        module.remove -> MaterialTheme.colorScheme.surfaceContainerHigh.withoutTint()
                        operations.active -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    fallbackContentColor = when {
                        module.remove -> MaterialTheme.colorScheme.onSurfaceVariant
                        operations.active -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
            },
            secondaryLabelContent = module.version.takeIf { it.isNotBlank() }?.let { version -> { WearAutoMarqueeText(version) } },
            titleContent = {
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    WearAutoMarqueeText(
                        module.name,
                        Modifier.weight(1f, fill = false),
                        textDecoration = if (module.remove) TextDecoration.LineThrough else TextDecoration.None,
                    )
                    if (module.metamodule) WearBadge(stringResource(WearR.string.wear_meta_badge))
                }
            },
        )
    }
    if (actions.isEmpty()) {
        WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding), button)
    } else {
        WearModuleSwipeActions(spec, scrolling, actions.first(), actions.getOrNull(1), content = button)
    }
}

private fun Color.withoutTint(): Color {
    val tone = Hct.fromInt(toArgb()).tone
    return Color(Hct.from(0.0, 0.0, tone).toInt()).copy(alpha = alpha)
}
