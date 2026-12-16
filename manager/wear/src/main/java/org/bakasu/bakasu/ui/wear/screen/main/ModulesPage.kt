package org.bakasu.bakasu.ui.wear.screen.main

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Wysiwyg
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.lazy.TransformationSpec
import com.materialkolor.hct.Hct
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.shortcut.ModuleShortcutRepository
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleActions
import org.bakasu.bakasu.domain.model.ModuleShortcutType
import org.bakasu.bakasu.domain.usecase.ResolveInstalledModuleIconUseCase
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleUiEvent
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.Badge
import org.bakasu.bakasu.ui.wear.component.CatalogModuleIcon
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.ModuleSwipeActions
import org.bakasu.bakasu.ui.wear.component.RefreshItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun installedModuleIcons(): Map<String, CatalogModule> {
    val resolveIcons = koinInject<ResolveInstalledModuleIconUseCase>()
    return remember(resolveIcons) { resolveIcons() }.collectAsStateWithLifecycle(emptyMap()).value
}

@Composable
fun ModuleEvents() {
    val context = LocalContext.current
    val moduleViewModel = koinActivityViewModel<ModuleViewModel>()
    val shortcuts = koinInject<ModuleShortcutRepository>()
    val operationFailedText = stringResource(R.string.operation_failed)
    val rebootToApplyText = stringResource(R.string.reboot_to_apply)
    val failedEnable = stringResource(R.string.module_failed_to_enable)
    val failedDisable = stringResource(R.string.module_failed_to_disable)
    val failedUninstall = stringResource(R.string.module_uninstall_failed)

    LaunchedEffect(moduleViewModel, rebootToApplyText, failedEnable, failedDisable, failedUninstall, operationFailedText) {
        moduleViewModel.events.collect { event ->
            when (event) {
                is ModuleUiEvent.Error -> {
                    makeText(context, event.message, LENGTH_SHORT).show()
                }

                ModuleUiEvent.RefreshCompleted -> Unit

                ModuleUiEvent.LocalNetworkPermissionRequired -> Unit

                is ModuleUiEvent.EnabledChanged -> {
                    if (event.successful) {
                        moduleViewModel.dispatch(ModuleUiAction.Refresh())
                        makeText(context, rebootToApplyText, LENGTH_SHORT).show()
                        return@collect
                    }
                    val moduleName = moduleViewModel.uiState.value.moduleList
                        .find { it.dirId == event.moduleId }
                        ?.name ?: event.moduleId
                    val message = if (event.enabled) failedEnable else failedDisable
                    makeText(context, message.format(moduleName), LENGTH_SHORT).show()
                }

                is ModuleUiEvent.RemovedChanged -> {
                    if (event.successful) {
                        val module = moduleViewModel.uiState.value.moduleList.firstOrNull { it.dirId == event.moduleId }
                        moduleViewModel.dispatch(ModuleUiAction.Refresh())
                        if (event.removed) {
                            val cleaned = module == null || shortcuts.deleteAll(module.id)
                            makeText(context, if (cleaned) rebootToApplyText else operationFailedText, LENGTH_SHORT).show()
                        }
                        return@collect
                    }
                    val moduleName = moduleViewModel.uiState.value.moduleList
                        .find { it.dirId == event.moduleId }
                        ?.name ?: event.moduleId
                    makeText(context, failedUninstall.format(moduleName), LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
internal fun installedModulesViewModel(): ModuleViewModel {
    val viewModel = koinActivityViewModel<ModuleViewModel>()
    LaunchedEffect(viewModel) { viewModel.dispatch(ModuleUiAction.LoadInitialData) }
    return viewModel
}

@Composable
fun ModulesPage(
    onModuleClick: (String) -> Unit,
    onOpenPanel: () -> Unit,
    onWebUi: (InstalledModule) -> Unit = {},
    onExecute: (InstalledModule) -> Unit = {},
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    hasOperationsPanel: Boolean = false,
    onAddShortcut: (InstalledModule, ModuleShortcutType) -> Unit,
) {
    val viewModel = installedModulesViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val moduleIcons = installedModuleIcons()
    val loading = state.isRefreshing && state.moduleList.isEmpty() && state.search.isEmpty()
    Box(Modifier.padding(top = 7.dp).clipToBounds()) {
        ScreenList(
            pageTitle = stringResource(R.string.module),
            isLoading = loading,
            isRefreshing = state.isRefreshing && !loading,
            backToTop = true,
            listState = listState,
            onOpenPanel = onOpenPanel,
            panelLabel = stringResource(AppR.string.wear_operations),
            hasOperationsPanel = hasOperationsPanel,
        ) { spec ->
            if (state.moduleList.isEmpty()) {
                item {
                    EmptyState(spec, Icons.Rounded.Extension, stringResource(R.string.module_empty))
                }
            }
            moduleItems(state, spec, listState, moduleIcons, onModuleClick, onWebUi, onExecute, onAddShortcut)
        }
    }
}

fun TransformingLazyColumnScope.moduleItems(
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
        ModuleItem(
            spec, module, onModuleClick, listState.isScrollInProgress,
            onWebUi, onExecute, moduleIcons[module.id], onAddShortcut,
            removalPending = module.dirId in state.pendingRemovals,
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.ModuleItem(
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
                IconAction(
                    Icons.AutoMirrored.Rounded.Wysiwyg,
                    stringResource(AppR.string.wear_webui),
                    onClick = { onWebUi(module) },
                    onLongClick = { onAddShortcut(module, ModuleShortcutType.WebUI) },
                    onLongClickLabel = stringResource(R.string.module_shortcut_title),
                ),
            )
        }
        if (operations.canExecute) {
            add(
                IconAction(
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
        SettingsJumpPageWidget(
            spec,
            module.name,
            onClick = { onModuleClick(module.id) },
            largeIcon = true,
            contentPadding = ButtonDefaults.ContentPadding,
            transformed = false,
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
                CatalogModuleIcon(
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
            secondaryLabelContent = module.version.takeIf { it.isNotBlank() }?.let { version -> { AutoMarqueeText(version) } },
            titleContent = {
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AutoMarqueeText(
                        module.name,
                        Modifier.weight(1f, fill = false),
                        textDecoration = if (module.remove) TextDecoration.LineThrough else TextDecoration.None,
                    )
                    if (module.metamodule) Badge(stringResource(AppR.string.wear_meta_badge))
                }
            },
        )
    }
    if (actions.isEmpty()) {
        RefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding), button)
    } else {
        ModuleSwipeActions(spec, scrolling, actions.first(), secondary = actions.getOrNull(1), content = button)
    }
}

private fun Color.withoutTint(): Color {
    val tone = Hct.fromInt(toArgb()).tone
    return Color(Hct.from(0.0, 0.0, tone).toInt()).copy(alpha = alpha)
}
