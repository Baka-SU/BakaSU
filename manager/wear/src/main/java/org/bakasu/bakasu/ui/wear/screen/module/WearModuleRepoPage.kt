package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.DownloadModuleInfo
import org.bakasu.bakasu.domain.model.ModuleCatalogFailure
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.bakasu.bakasu.domain.model.ModuleReleaseAsset
import org.bakasu.bakasu.domain.usecase.GetLastScriptRunUseCase
import org.bakasu.bakasu.ui.component.markdown.rememberDocumentContentState
import org.bakasu.bakasu.ui.viewmodel.ModuleDetailUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleDetailViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoUiState
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoViewModel
import org.bakasu.bakasu.ui.viewmodel.formatFileSize
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearBadge
import org.bakasu.bakasu.ui.wear.component.WearCatalogModuleIcon
import org.bakasu.bakasu.ui.wear.component.WearDocumentTheme
import org.bakasu.bakasu.ui.wear.component.WearEmptyState
import org.bakasu.bakasu.ui.wear.component.WearIconAction
import org.bakasu.bakasu.ui.wear.component.WearIconButtonGroup
import org.bakasu.bakasu.ui.wear.component.WearInfoCard
import org.bakasu.bakasu.ui.wear.component.WearInfoRow
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureContent
import org.bakasu.bakasu.ui.wear.component.WearLoadFailureScreen
import org.bakasu.bakasu.ui.wear.component.WearModuleDownloadScreen
import org.bakasu.bakasu.ui.wear.component.WearPageHeader
import org.bakasu.bakasu.ui.wear.component.WearScaledItem
import org.bakasu.bakasu.ui.wear.component.WearSearchPage
import org.bakasu.bakasu.ui.wear.component.WearSectionHeader
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.wearRepositoryFailureText
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun WearModuleRepoPage(
    viewModel: ModuleRepoViewModel,
    onBack: () -> Unit,
    onOpenPanel: (() -> Unit)?,
    hasOperationsPanel: Boolean = false,
    isPageLoading: Boolean = false,
    onEditSearch: (() -> Unit)? = null,
    onOpen: (CatalogModule) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var retryLoading by remember(viewModel) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    WearModuleRepoPage(
        state,
        onBack,
        onOpenPanel,
        hasOperationsPanel,
        isPageLoading = isPageLoading || retryLoading,
        onEditSearch = onEditSearch,
        onRetry = {
            retryLoading = true
            scope.launch {
                try {
                    viewModel.refresh().join()
                } finally {
                    retryLoading = false
                }
            }
        },
        onOpen = onOpen,
    )
}

@Composable
internal fun WearModuleRepoPage(
    state: ModuleRepoUiState,
    onBack: () -> Unit,
    onOpenPanel: (() -> Unit)?,
    hasOperationsPanel: Boolean = false,
    isPageLoading: Boolean = false,
    onEditSearch: (() -> Unit)? = null,
    onRetry: () -> Unit,
    onOpen: (CatalogModule) -> Unit,
) {
    val loading = isPageLoading || state.modules.isEmpty() && state.isRefreshing && !state.isPullRefreshing
    val failure = state.failures[state.repositoryUrl]
    val failed = !loading && !state.isRefreshing && failure != null
    WearList(
        pageTitle = stringResource(R.string.module_repo),
        isLoading = loading && onEditSearch == null,
        isRefreshing = loading && onEditSearch != null || state.isRefreshing && state.isPullRefreshing && !loading,
        onBack = onBack,
        onConfirm = if (failed) onRetry else null,
        confirmLabel = if (failed) stringResource(R.string.network_retry) else null,
        backToTop = !failed,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = hasOperationsPanel,
        panelLabel = stringResource(WearR.string.wear_operations),
    ) { spec ->
        if (onEditSearch != null) {
            item { WearActionButton(spec, Icons.Rounded.Search, state.search, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
        }
        if (loading) return@WearList
        if (failed) {
            item {
                WearLoadFailureContent(spec, wearRepositoryFailureText(failure))
            }
        } else if (state.modules.isEmpty() && !state.isRefreshing) {
            item {
                WearEmptyState(spec, Icons.Rounded.Cloud, stringResource(state.content.resId ?: WearR.string.wear_catalog_empty))
            }
        }
        LazySegmentedColumn(if (failed) emptyList() else state.modules, { it.catalogId }) { module ->
            WearSettingsJumpPageWidget(
                spec,
                module.moduleName,
                { onOpen(module) },
                iconContent = {
                    val iconSize = with(LocalDensity.current) {
                        MaterialTheme.typography.labelMedium.lineHeight.toDp() + MaterialTheme.typography.labelSmall.lineHeight.toDp()
                    }.coerceAtLeast(ButtonDefaults.LargeIconSize)
                    WearCatalogModuleIcon(module, iconSize)
                },
                largeIcon = true,

                description = module.summary.ifBlank { module.moduleId },
                titleBadge = if (module.metamodule) stringResource(R.string.module_meta_label) else null,
            )
        }
    }
}

@Composable
internal fun WearModuleRepoSearchPage(viewModel: ModuleRepoViewModel, onBack: () -> Unit, onSubmit: (String) -> Unit, onAdvanced: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    WearSearchPage(stringResource(R.string.search_modules), "repository:${state.repositoryUrl}", state.search, onBack, onAdvanced) {
        onSubmit(it)
    }
}

/** Each detail route loads from the server; closing it releases its document state. */
@Composable
private fun catalogModuleViewModel(moduleId: String, repositoryUrl: String): ModuleDetailViewModel {
    val viewModel = koinViewModel<ModuleDetailViewModel>(
        key = "wear-catalog-$repositoryUrl#$moduleId",
        parameters = { parametersOf(moduleId, repositoryUrl) },
    )
    return viewModel
}

@Composable
private fun rememberModuleDownload(module: CatalogModule?, installer: WearModuleInstaller): (ModuleReleaseAsset) -> Unit {
    var pendingAsset by remember { mutableStateOf<ModuleReleaseAsset?>(null) }
    val thenInstall = stringResource(WearR.string.wear_download_then_install)
    val asset = pendingAsset
    val confirmDialog = rememberWearConfirmDialog(
        title = stringResource(WearR.string.wear_download_confirm_title),
        message = if (asset != null) stringResource(WearR.string.wear_catalog_summary, asset.name, formatFileSize(asset.size ?: 0L)) + "\n" + thenInstall else "",
        icon = Icons.Rounded.Download,
    ) {
        if (module != null && !module.isScript && asset != null) installer.download(module, asset)
    }
    return { asset ->
        pendingAsset = asset
        confirmDialog.show()
    }
}

@Composable
internal fun WearOnlineModulePage(
    moduleId: String,
    repositoryUrl: String,
    onBack: () -> Unit,
    onLink: (String) -> Unit,
    onSection: (String) -> Unit,
    installer: WearModuleInstaller,
) {
    val viewModel = catalogModuleViewModel(moduleId, repositoryUrl)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val module = state.module
    val requestDownload = rememberModuleDownload(module, installer)
    if (!state.loading && (state.error != null || state.repositoryFailure != null)) {
        WearLoadFailureScreen(
            if (state.error == ModuleCatalogFailure.NotFound) stringResource(R.string.repo_module_unavailable) else wearRepositoryFailureText(state.repositoryFailure),
            onBack,
            { viewModel.dispatch(ModuleDetailUiAction.Retry) },
        )
        return
    }
    WearList(isLoading = state.loading, onBack = onBack, backToTop = true) { spec ->
        if (module == null) item { WearPageHeader(spec, stringResource(R.string.module_repo)) }
        if (module != null) {
            item {
                WearScaledItem(spec, Modifier.fillMaxWidth().minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        WearCatalogModuleIcon(module, 52.dp)
                        Text(
                            module.moduleName,
                            modifier = Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (module.metamodule) {
                            WearBadge(stringResource(R.string.module_meta_label), Modifier.padding(top = 4.dp))
                        }
                        if (module.authors.isNotBlank()) {
                            Text(
                                module.authors,
                                modifier = Modifier.padding(top = 2.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (module.latestRelease.isNotBlank()) {
                            Text(
                                module.latestRelease,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            val latest = module.releases.firstNotNullOfOrNull { it.assets.firstOrNull() }
            if (module.isScript) {
                item {
                    val history = koinInject<GetLastScriptRunUseCase>()
                    val lastRun by remember(module.moduleId, history) { history.observe(module.moduleId) }.collectAsStateWithLifecycle(initialValue = null)
                    val summary = lastRun?.let { record ->
                        val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(record.time))
                        record.versionCode?.let { stringResource(R.string.script_last_run_version, time, it, record.exitCode) }
                            ?: stringResource(R.string.script_last_run, time, record.exitCode)
                    } ?: stringResource(R.string.script_never_run)
                    WearInfoCard(spec) {
                        WearInfoRow(Icons.Rounded.Code, stringResource(R.string.module_repo_script_badge), summary)
                    }
                }
            }
            item {
                WearIconButtonGroup(
                    spec,
                    listOfNotNull(
                        WearIconAction(Icons.Rounded.Download, stringResource(WearR.string.wear_download), { if (latest != null) requestDownload(latest) }, latest != null && !module.isScript, primary = true),
                        module.sourceUrl.takeIf { it.isNotBlank() }?.let { url ->
                            WearIconAction(Icons.Rounded.Code, stringResource(R.string.source_code), { onLink(url) })
                        },
                    ),
                )
            }
            item { WearSectionHeader(spec, stringResource(WearR.string.wear_module_data)) }
            val sections = listOf(
                Triple("readme", R.string.readme, WearR.string.wear_readme_summary) to Icons.Rounded.Article,
                Triple("releases", R.string.release, WearR.string.wear_release_summary) to Icons.Rounded.Tag,
                Triple("info", R.string.info, WearR.string.wear_info_summary) to Icons.Rounded.Info,
            )
            SegmentedColumn(sections, { it.first.first }) { (section, icon) ->
                val (target, label, summary) = section
                WearSettingsJumpPageWidget(spec, stringResource(label), { onSection(target) }, icon = icon, description = stringResource(summary))
            }
            val authors = module.authorList.filter { it.name.isNotBlank() }
            if (authors.isNotEmpty()) {
                item { WearSectionHeader(spec, stringResource(WearR.string.wear_authors_source)) }
                LazySegmentedColumn(authors, { "${it.name}:${it.link}" }) { author ->
                    val colors = ButtonDefaults.filledTonalButtonColors()
                    WearSettingsJumpPageWidget(
                        spec,
                        author.name,
                        { onLink(author.link) },
                        icon = Icons.Rounded.Person,
                        description = stringResource(WearR.string.wear_author_summary),
                        enabled = author.link.isNotBlank(),
                        colors = colors.copy(
                            disabledContainerColor = colors.containerColor,
                            disabledContentColor = colors.contentColor,
                            disabledSecondaryContentColor = colors.secondaryContentColor,
                            disabledIconColor = colors.iconColor,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun WearOnlineModuleSectionPage(moduleId: String, repositoryUrl: String, section: String, onBack: () -> Unit, installer: WearModuleInstaller) {
    val viewModel = catalogModuleViewModel(moduleId, repositoryUrl)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val module = state.module
    val requestDownload = rememberModuleDownload(module, installer)
    val readme = module?.let { state.documents[it.readmeUrl.ifBlank { it.sourceUrl }] }
    LaunchedEffect(module?.catalogId, module?.detailLoaded, module?.registryMetadata?.buildId, state.loading, section) {
        if (section == "readme" && !state.loading && module?.detailLoaded == true) viewModel.loadReadme()
    }
    if (!state.loading && (state.error != null || state.repositoryFailure != null || section == "readme" && readme?.failed == true)) {
        WearLoadFailureScreen(
            if (state.error == ModuleCatalogFailure.NotFound) stringResource(R.string.repo_module_unavailable) else wearRepositoryFailureText(state.repositoryFailure ?: readme?.failure),
            onBack,
            { if (section == "readme" && readme?.failed == true) viewModel.loadReadme(retry = true) else viewModel.dispatch(ModuleDetailUiAction.Retry) },
        )
        return
    }
    if (section == "readme") {
        WearModuleReadmePage(
            document = readme?.document,
            loading = state.loading || module != null && (!module.detailLoaded || readme == null || readme.loading),
            onBack = onBack,
        )
        return
    }
    val loading = state.loading
    val hasContent = module != null
    WearList(pageTitle = module?.moduleName ?: stringResource(R.string.module_repo), isLoading = loading && !hasContent, isRefreshing = loading && hasContent, onBack = onBack) { spec ->
        if (module != null) {
            when (section) {
                "releases" -> {
                    if (module.releases.isEmpty()) {
                        item { WearEmptyState(spec, Icons.Rounded.Tag, stringResource(R.string.repo_no_releases)) }
                    }
                    // Each release keeps its own files, so an earlier version can still be downloaded.
                    module.releases.forEach { release ->
                        item { WearSectionHeader(spec, release.name.ifBlank { release.tagName }) }
                        val description = HtmlCompat.fromHtml(release.descriptionHTML, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
                        if (release.publishedAt.isNotBlank() || description.isNotBlank()) {
                            item {
                                WearInfoCard(spec) {
                                    if (release.publishedAt.isNotBlank()) Text(release.publishedAt, style = MaterialTheme.typography.labelSmall)
                                    if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        items(release.assets, key = { it.downloadUrl }) { asset ->
                            WearActionButton(
                                spec,
                                Icons.Rounded.Download,
                                asset.name,
                                { requestDownload(asset) },
                                secondaryText = asset.size?.let(::formatFileSize),
                                enabled = !module.isScript,
                            )
                        }
                    }
                }

                else -> item {
                    WearInfoCard(spec) {
                        Text(module.moduleId, style = MaterialTheme.typography.titleSmall)
                        if (module.summary.isNotBlank()) Text(module.summary, style = MaterialTheme.typography.bodySmall)
                        if (module.authors.isNotBlank()) Text(module.authors, style = MaterialTheme.typography.bodySmall)
                        if (module.latestRelease.isNotBlank()) Text(module.latestRelease, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/**
 * One service-owned module download, observed while this route is open. Closing the route keeps
 * the transfer running; a verified file completed here goes to [onDownloaded].
 */
@Composable
internal fun WearModuleDownloadPage(route: WearRoute.OnlineModuleDownload, onDownloaded: (String) -> Unit) {
    val viewModel = koinViewModel<ModuleDownloadViewModel>()
    val downloadState = viewModel.state.collectAsStateWithLifecycle()
    val download by downloadState
    val asset = remember(route) { route.asset() }
    LaunchedEffect(viewModel) {
        if (viewModel.state.value.phase == null) viewModel.start(asset, DownloadModuleInfo(route.name, route.iconUrl, route.iconOrigin, route.moduleId))
    }
    LaunchedEffect(download.resultUri) {
        download.resultUri?.let(onDownloaded)
    }
    WearModuleDownloadScreen(
        route.name,
        download,
        // Read through the state when the ring draws, not captured once.
        fraction = { downloadState.value.fraction ?: 0f },
        iconUrl = route.iconUrl,
        iconOrigin = route.iconOrigin,
    )
}

@Composable
internal fun WearModuleRepoSortPage(viewModel: ModuleRepoViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    WearList(onBack = onBack) { spec ->
        item { WearPageHeader(spec, stringResource(WearR.string.wear_sort)) }
        item {
            WearSettingsSwitchWidget(spec, stringResource(R.string.module_sort_star_first), state.sortStargazerCountFirst, { viewModel.dispatch(ModuleRepoUiAction.SetStarsFirst(it)) }, icon = Icons.Rounded.Star)
        }
    }
}

@Composable
internal fun WearModuleReadmePage(document: ModuleReadme?, loading: Boolean, onBack: () -> Unit) {
    WearDocumentTheme {
        val listState = rememberTransformingLazyColumnState()
        val nativeDocument = rememberDocumentContentState(document) { index -> listState.scrollToItem(index + 1) }
        val hasContent = document?.content?.isNotBlank() == true
        WearList(
            pageTitle = stringResource(R.string.readme),
            isLoading = loading || hasContent && nativeDocument == null,
            onBack = onBack,
            listState = listState,
            backToTop = true,
        ) { spec ->
            if (!loading && !hasContent) {
                item { WearEmptyState(spec, Icons.Rounded.Article, stringResource(R.string.repo_no_readme)) }
            }
            items(nativeDocument?.itemCount ?: 0) { index -> nativeDocument?.Item(index, horizontalPadding = 0.dp) }
        }
    }
}
