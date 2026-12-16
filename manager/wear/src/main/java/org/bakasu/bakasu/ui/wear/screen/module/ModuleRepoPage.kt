package org.bakasu.bakasu.ui.wear.screen.module

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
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
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.domain.model.ModuleCatalogFailure
import org.bakasu.bakasu.domain.model.ModuleReleaseAsset
import org.bakasu.bakasu.domain.usecase.GetLastScriptRunUseCase
import org.bakasu.bakasu.ui.util.assetPresentation
import org.bakasu.bakasu.ui.util.releasePresentation
import org.bakasu.bakasu.ui.viewmodel.ModuleDetailUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleDetailViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoUiState
import org.bakasu.bakasu.ui.viewmodel.ModuleRepoViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.viewmodel.formatFileSize
import org.bakasu.bakasu.ui.wear.Navigator
import org.bakasu.bakasu.ui.wear.OperationsPage
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.Badge
import org.bakasu.bakasu.ui.wear.component.CatalogModuleIcon
import org.bakasu.bakasu.ui.wear.component.DocumentPage
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.IconAction
import org.bakasu.bakasu.ui.wear.component.IconButtonGroup
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.LoadFailureScreen
import org.bakasu.bakasu.ui.wear.component.ModuleDownloadScreen
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScaledItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SearchPage
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.repositoryFailureText
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberSearchSubmission
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun rememberRepositoryPageLoading(): Boolean {
    val viewModel = koinActivityViewModel<ModuleRepoViewModel>()
    val catalog = viewModel.state.collectAsStateWithLifecycle()
    val url by remember(catalog) { derivedStateOf { catalog.value.repositoryUrl } }
    var loading by remember(url) { mutableStateOf(url != null) }
    LaunchedEffect(viewModel, url) {
        if (url == null) return@LaunchedEffect
        val request = viewModel.refresh()
        try {
            request.join()
        } finally {
            request.cancel()
            loading = false
        }
    }
    return loading
}

@Composable
fun ModuleRepoPage(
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
    ModuleRepoPage(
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
private fun ModuleRepoPage(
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
    ScreenList(
        pageTitle = stringResource(R.string.module_repo),
        isLoading = loading && onEditSearch == null,
        isRefreshing = loading && onEditSearch != null || state.isRefreshing && state.isPullRefreshing && !loading,
        onBack = onBack,
        onConfirm = if (failed) onRetry else null,
        confirmLabel = if (failed) stringResource(R.string.network_retry) else null,
        backToTop = !failed,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = hasOperationsPanel,
        panelLabel = stringResource(AppR.string.wear_operations),
    ) { spec ->
        if (onEditSearch != null) {
            item { ActionButton(spec, Icons.Rounded.Search, state.search, onEditSearch, colors = ButtonDefaults.filledTonalButtonColors()) }
        }
        if (loading) return@ScreenList
        if (failed) {
            item {
                LoadFailureContent(spec, repositoryFailureText(failure))
            }
        } else if (state.modules.isEmpty() && !state.isRefreshing) {
            item {
                EmptyState(spec, Icons.Rounded.Cloud, stringResource(state.content.resId ?: AppR.string.wear_catalog_empty))
            }
        }
        lazySegmentedColumn(if (failed) emptyList() else state.modules, { it.catalogId }) { module ->
            SettingsJumpPageWidget(
                spec,
                module.moduleName,
                { onOpen(module) },
                iconContent = {
                    val iconSize = with(LocalDensity.current) {
                        MaterialTheme.typography.labelMedium.lineHeight.toDp() + MaterialTheme.typography.labelSmall.lineHeight.toDp()
                    }.coerceAtLeast(ButtonDefaults.LargeIconSize)
                    CatalogModuleIcon(module, iconSize)
                },
                largeIcon = true,

                description = module.summary.ifBlank { module.moduleId },
                titleBadge = if (module.metamodule) stringResource(R.string.module_meta_label) else null,
            )
        }
    }
}

@Composable
fun ModuleRepoSearchPage(viewModel: ModuleRepoViewModel, onBack: () -> Unit, onSubmit: (String) -> Unit, onAdvanced: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SearchPage(stringResource(R.string.search_modules), "repository:${state.repositoryUrl}", state.search, onBack, onAdvanced) {
        onSubmit(it)
    }
}

@Composable
private fun catalogModuleViewModel(moduleId: String, repositoryUrl: String): ModuleDetailViewModel {
    val viewModel = koinViewModel<ModuleDetailViewModel>(
        key = "wear-catalog-$repositoryUrl#$moduleId",
        parameters = { parametersOf(moduleId, repositoryUrl) },
    )
    return viewModel
}

@Composable
private fun rememberModuleDownload(module: CatalogModule?, installer: ModuleInstaller): (ModuleReleaseAsset) -> Unit {
    var pendingAsset by remember { mutableStateOf<ModuleReleaseAsset?>(null) }
    val thenInstall = stringResource(AppR.string.wear_download_then_install)
    val asset = pendingAsset
    val confirmDialog = rememberConfirmDialog(
        title = stringResource(AppR.string.wear_download_confirm_title),
        message = if (asset != null) stringResource(AppR.string.wear_catalog_summary, asset.name, formatFileSize(asset.size ?: 0L)) + "\n" + thenInstall else "",
        icon = Icons.Rounded.Download,
    ) {
        if (module != null && asset != null && module.assetPresentation(asset, ManagerDevice.WEAR).downloadable) installer.download(module, asset)
    }
    return { asset ->
        pendingAsset = asset
        confirmDialog.show()
    }
}

@Composable
fun OnlineModulePage(
    moduleId: String,
    repositoryUrl: String,
    onBack: () -> Unit,
    onLink: (String) -> Unit,
    onSection: (String) -> Unit,
    installer: ModuleInstaller,
) {
    val viewModel = catalogModuleViewModel(moduleId, repositoryUrl)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val module = state.module
    val requestDownload = rememberModuleDownload(module, installer)
    val authors = remember(module?.authorList) { module?.authorList?.filter { it.name.isNotBlank() }.orEmpty() }
    if (!state.loading && (state.error != null || state.repositoryFailure != null)) {
        LoadFailureScreen(
            if (state.error == ModuleCatalogFailure.NotFound) stringResource(R.string.repo_module_unavailable) else repositoryFailureText(state.repositoryFailure),
            onBack,
            { viewModel.dispatch(ModuleDetailUiAction.Retry) },
        )
        return
    }
    ScreenList(isLoading = state.loading, onBack = onBack, backToTop = true) { spec ->
        if (module == null) item { PageHeader(spec, stringResource(R.string.module_repo)) }
        if (module != null) {
            item {
                ScaledItem(
                    Modifier.fillMaxWidth().minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    spec,
                    {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            CatalogModuleIcon(module, 52.dp)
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
                                Badge(stringResource(R.string.module_meta_label), Modifier.padding(top = 4.dp))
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
                    },
                )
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
                    InfoCard(spec) {
                        InfoRow(Icons.Rounded.Code, stringResource(R.string.module_repo_script_badge), summary)
                    }
                }
            }
            item {
                IconButtonGroup(
                    spec,
                    listOfNotNull(
                        IconAction(Icons.Rounded.Download, stringResource(AppR.string.wear_download), { if (latest != null) requestDownload(latest) }, latest != null && module.assetPresentation(latest, ManagerDevice.WEAR).downloadable, primary = true),
                        module.sourceUrl.takeIf { it.isNotBlank() }?.let { url ->
                            IconAction(Icons.Rounded.Code, stringResource(R.string.source_code), { onLink(url) })
                        },
                    ),
                )
            }
            item { SectionHeader(spec, stringResource(AppR.string.wear_module_data)) }
            val sections = listOf(
                Triple("readme", R.string.readme, AppR.string.wear_readme_summary) to Icons.AutoMirrored.Rounded.Article,
                Triple("releases", R.string.release, AppR.string.wear_release_summary) to Icons.Rounded.Tag,
                Triple("info", R.string.info, AppR.string.wear_info_summary) to Icons.Rounded.Info,
            )
            lazySegmentedColumn(sections, { it.first.first }) { (section, icon) ->
                val (target, label, summary) = section
                SettingsJumpPageWidget(spec, stringResource(label), { onSection(target) }, icon = icon, description = stringResource(summary))
            }
            if (authors.isNotEmpty()) {
                item { SectionHeader(spec, stringResource(AppR.string.wear_authors_source)) }
                lazySegmentedColumn(authors, { "${it.name}:${it.link}" }) { author ->
                    val colors = ButtonDefaults.filledTonalButtonColors()
                    SettingsJumpPageWidget(
                        spec,
                        author.name,
                        { onLink(author.link) },
                        icon = Icons.Rounded.Person,
                        description = stringResource(AppR.string.wear_author_summary),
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
fun OnlineModuleSectionPage(moduleId: String, repositoryUrl: String, section: String, onBack: () -> Unit, installer: ModuleInstaller) {
    val viewModel = catalogModuleViewModel(moduleId, repositoryUrl)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val module = state.module
    val releases = remember(module?.releases, module?.isScript) {
        val catalog = module ?: return@remember emptyList()
        catalog.releases.map { release ->
            val presentation = catalog.releasePresentation(release, ManagerDevice.WEAR)
            presentation to presentation.plainTextDescription()
        }
    }
    val requestDownload = rememberModuleDownload(module, installer)
    val readme = module?.let { state.documents[it.readmeUrl.ifBlank { it.sourceUrl }] }
    LaunchedEffect(module?.catalogId, module?.detailLoaded, module?.registryMetadata?.buildId, state.loading, section) {
        if (section == "readme" && !state.loading && module?.detailLoaded == true) viewModel.loadReadme()
    }
    if (!state.loading && (state.error != null || state.repositoryFailure != null)) {
        LoadFailureScreen(
            if (state.error == ModuleCatalogFailure.NotFound) stringResource(R.string.repo_module_unavailable) else repositoryFailureText(state.repositoryFailure ?: readme?.failure),
            onBack,
            { if (section == "readme" && readme?.failed == true) viewModel.loadReadme(retry = true) else viewModel.dispatch(ModuleDetailUiAction.Retry) },
        )
        return
    }
    if (section == "readme") {
        DocumentPage(
            title = stringResource(R.string.readme),
            emptyText = stringResource(R.string.repo_no_readme),
            error = if (readme?.failed == true) repositoryFailureText(readme.failure) else null,
            onRetry = { viewModel.loadReadme(retry = true) },
            document = readme?.document,
            loading = state.loading || module != null && (!module.detailLoaded || readme == null || readme.loading),
            onBack = onBack,
        )
        return
    }
    val loading = state.loading
    val hasContent = module != null
    ScreenList(pageTitle = module?.moduleName ?: stringResource(R.string.module_repo), isLoading = loading && !hasContent, isRefreshing = loading && hasContent, onBack = onBack) { spec ->
        if (module != null) {
            when (section) {
                "releases" -> {
                    if (module.releases.isEmpty()) {
                        item { EmptyState(spec, Icons.Rounded.Tag, stringResource(R.string.repo_no_releases)) }
                    }
                    releases.forEach { (release, description) ->
                        val releaseKey = "${release.versionCode ?: release.tagName}:${release.assets.firstOrNull()?.asset?.downloadUrl.orEmpty()}"
                        item(key = "$releaseKey:heading") { SectionHeader(spec, release.name) }
                        if (release.publishedAt.isNotBlank() || description.isNotBlank()) {
                            item(key = "$releaseKey:description") {
                                InfoCard(spec) {
                                    if (release.publishedAt.isNotBlank()) Text(release.publishedAt, style = MaterialTheme.typography.labelSmall)
                                    if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        items(
                            release.assets.filter { it.visible },
                            key = { "$releaseKey:asset:${it.asset.name}:${it.asset.downloadUrl}" },
                            contentType = { "release-asset" },
                        ) { asset ->
                            ActionButton(
                                spec,
                                Icons.Rounded.Download,
                                asset.name,
                                { requestDownload(asset.asset) },
                                secondaryText = asset.size?.let(::formatFileSize),
                                enabled = asset.downloadable,
                            )
                        }
                    }
                }

                else -> item {
                    InfoCard(spec) {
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

@Composable
fun ModuleDownloadPage(route: Route.OnlineModuleDownload, onDownloaded: (String) -> Unit) {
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
    ModuleDownloadScreen(
        route.name,
        download,
        fraction = { downloadState.value.fraction ?: 0f },
        iconUrl = route.iconUrl,
        iconOrigin = route.iconOrigin,
    )
}

@Composable
fun ModuleRepoSortPage(viewModel: ModuleRepoViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_sort)) }
        item {
            SettingsSwitchWidget(spec, stringResource(R.string.module_sort_star_first), state.sortStargazerCountFirst, { viewModel.dispatch(ModuleRepoUiAction.SetStarsFirst(it)) }, icon = Icons.Rounded.Star)
        }
    }
}

internal fun EntryProviderScope<NavKey>.repositoryEntries(
    navigator: Navigator,
    installer: ModuleInstaller,
    repositoryPageLoading: Boolean,
    onLink: (String) -> Unit,
) {
    entry<Route.ModuleRepo>(clazzContentKey = { it.toString() }) {
        val moduleRepoViewModel = koinActivityViewModel<ModuleRepoViewModel>()
        navigator.ClearSearchOnPop(Route.ModuleRepo) { moduleRepoViewModel.dispatch(ModuleRepoUiAction.Search("")) }
        ModuleRepoPage(
            moduleRepoViewModel,
            navigator::back,
            { navigator.open(Route.Operations(OperationsPage.Repository)) },
            hasOperationsPanel = true,
            isPageLoading = repositoryPageLoading,
        ) { navigator.open(Route.OnlineModule(it.moduleId, it.repositoryUrl)) }
    }
    entry<Route.ModuleRepoSearch> {
        val moduleRepoViewModel = koinActivityViewModel<ModuleRepoViewModel>()
        key(navigator.searchInputVisit) {
            val submission = rememberSearchSubmission(navigator, Route.ModuleRepoSearch)
            ModuleRepoSearchPage(moduleRepoViewModel, navigator::back, onSubmit = {
                submission.submit(Route.ModuleRepoSearchResults, it) { query -> moduleRepoViewModel.dispatch(ModuleRepoUiAction.Search(query)) }
            }) { navigator.open(Route.ModuleRepoSort) }
        }
    }
    entry<Route.ModuleRepoSearchResults>(clazzContentKey = { it.toString() }) {
        val moduleRepoViewModel = koinActivityViewModel<ModuleRepoViewModel>()
        navigator.ClearSearchOnPop(Route.ModuleRepoSearchResults) { moduleRepoViewModel.dispatch(ModuleRepoUiAction.Search("")) }
        ModuleRepoPage(
            moduleRepoViewModel,
            navigator::back,
            onOpenPanel = null,
            onEditSearch = { navigator.open(Route.ModuleRepoSearch) },
            isPageLoading = repositoryPageLoading,
        ) { navigator.open(Route.OnlineModule(it.moduleId, it.repositoryUrl)) }
    }
    entry<Route.OnlineModule> { route ->
        OnlineModulePage(
            route.id,
            route.repositoryUrl,
            navigator::back,
            onLink,
            { navigator.open(Route.OnlineModuleSection(route.id, route.repositoryUrl, it)) },
            installer,
        )
    }
    entry<Route.OnlineModuleSection> { route ->
        OnlineModuleSectionPage(route.id, route.repositoryUrl, route.section, navigator::back, installer)
    }
    entry<Route.OnlineModuleDownload> { route ->
        val context = LocalContext.current
        val rejected = stringResource(R.string.repo_update_unverifiable)
        val moduleViewModel = if (route.update) koinActivityViewModel<ModuleViewModel>() else null
        ModuleDownloadPage(route) { uri ->
            installer.downloaded(route, uri, { module, verification -> moduleViewModel?.canInstallUpdate(module, verification) == true }) {
                makeText(context, rejected, LENGTH_SHORT).show()
            }
        }
    }
    entry<Route.ModuleRepoSort> {
        ModuleRepoSortPage(koinActivityViewModel(), navigator::back)
    }
    entry<Route.Downloads> {
        DownloadsPage(navigator::back, navigator::open)
    }
    entry<Route.Download> { route ->
        DownloadDetailPage(route, navigator::back, installer::confirm)
    }
    entry<Route.RepositorySources> {
        RepositorySourcesPage(navigator::back, { navigator.open(Route.AddRepository) }) { navigator.open(Route.RepositorySource(it)) }
    }
    entry<Route.AddRepository> {
        AddRepositoryPage(navigator::back)
    }
    entry<Route.RepositorySource> { route ->
        val moduleRepoViewModel = koinActivityViewModel<ModuleRepoViewModel>()
        val catalog by moduleRepoViewModel.state.collectAsStateWithLifecycle()
        RepositorySourcePage(route.url, catalog.repositoryUrl, navigator::back) { url ->
            moduleRepoViewModel.selectRepository(url)
            navigator.back()
            navigator.back()
        }
    }
}
