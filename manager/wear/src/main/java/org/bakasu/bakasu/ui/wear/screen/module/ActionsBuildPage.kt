package org.bakasu.bakasu.ui.wear.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsMessage
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.ui.viewmodel.ActionsBuildUiState
import org.bakasu.bakasu.ui.viewmodel.ActionsBuildViewModel
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.Chip
import org.bakasu.bakasu.ui.wear.component.ChipEmphasis
import org.bakasu.bakasu.ui.wear.component.DescriptionText
import org.bakasu.bakasu.ui.wear.component.ErrorDialog
import org.bakasu.bakasu.ui.wear.component.InfoRow
import org.bakasu.bakasu.ui.wear.component.ModuleHeader
import org.bakasu.bakasu.ui.wear.component.ModuleInfoCard
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.SubNavigation
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.ui.wear.rememberNavigator
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

private typealias FindConflict = suspend (InstalledModule, ActionsSource, Boolean) -> ActionsMessage?

@Composable
fun ActionsUpdatePage(
    module: InstalledModule,
    artifact: ActionsArtifact,
    findConflict: FindConflict,
    onBack: () -> Unit,
    onInstall: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    onSelectBuild: () -> Unit,
) {
    val viewModel = koinViewModel<ActionsBuildViewModel>()
    ActionsBuildNavigation(viewModel, Route.ModuleUpdate(module.id), findConflict, onBack, onInstall, onOpenLink) { state ->
        ScreenList(pageTitle = stringResource(R.string.module_update), onBack = onBack, isRefreshing = state.preparing) { spec ->
            item { ModuleHeader(spec, module) }
            item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Inventory2, artifact.source.repo, artifact.name) } }
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.Download,
                    stringResource(AppR.string.wear_update_download),
                    { viewModel.prepare(module, null, artifact) },
                    enabled = !state.preparing,
                    secondaryText = stringResource(AppR.string.wear_actions_run, artifact.run, artifact.attempt),
                )
            }
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.History,
                    stringResource(R.string.actions_select_build),
                    onSelectBuild,
                    enabled = !state.preparing,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
    }
}

@Composable
fun ActionsBuildsPage(
    module: InstalledModule,
    source: ActionsSource?,
    findConflict: FindConflict,
    onBack: () -> Unit,
    onInstall: (String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val viewModel = koinViewModel<ActionsBuildViewModel>()
    LaunchedEffect(viewModel, source) { if (source != null) viewModel.load(module.id, source) }
    ActionsBuildNavigation(viewModel, Route.ActionsBuilds(module.id), findConflict, onBack, onInstall, onOpenLink) { state ->
        var input by rememberSaveable { mutableStateOf("") }
        val select: (ActionsUpdates.RecentRun?) -> Unit = { run ->
            if (source != null) viewModel.prepare(module, ActionsUpdates.BuildSelection(source, run, input), null)
        }
        ScreenList(
            pageTitle = stringResource(R.string.actions_select_build),
            onBack = onBack,
            isRefreshing = state.loading || state.preparing,
            onConfirm = if (input.isBlank()) null else ({ select(null) }),
            confirmLabel = stringResource(R.string.actions_select_build),
            confirmEnabled = !state.preparing,
        ) { spec ->
            item { SectionHeader(spec, stringResource(R.string.actions_recent_runs)) }
            if (!state.loading && state.runs.isEmpty()) {
                item { DescriptionText(spec, state.message?.resolve(LocalResources.current) ?: stringResource(R.string.actions_no_recent_runs)) }
            }
            lazySegmentedColumn(state.runs, { it.id }) { run ->
                val label = stringResource(AppR.string.wear_actions_run, run.number, run.attempt)
                SettingsJumpPageWidget(
                    spec,
                    run.title.ifBlank { label },
                    { select(run) },
                    enabled = !state.preparing,
                    description = label.takeIf { run.title.isNotBlank() },
                )
            }
            item {
                SettingsTextFieldWidget(
                    spec,
                    stringResource(R.string.actions_run_input),
                    input,
                    { input = it },
                    icon = Icons.Rounded.Tag,
                    enabled = !state.preparing,
                )
            }
        }
    }
}

@Composable
private fun ActionsBuildNavigation(
    viewModel: ActionsBuildViewModel,
    initialRoute: Route,
    findConflict: FindConflict,
    onBack: () -> Unit,
    onInstall: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    content: @Composable (ActionsBuildUiState) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberNavigator(
        onLeave = { if (it == Route.ActionsReview) viewModel.discardReview(viewModel.state.value.failure) },
        onExit = onBack,
        initialRoute = initialRoute,
    )
    LaunchedEffect(state.review) {
        if (state.review != null) {
            navigator.open(Route.ActionsReview)
        } else if (navigator.top == Route.ActionsReview) {
            navigator.back()
        }
    }
    ErrorDialog(state.failure?.resolve(LocalResources.current), viewModel::clearFailure)
    SubNavigation(navigator) { route ->
        if (route == Route.ActionsReview) {
            ActionsReviewPage(viewModel, findConflict, navigator::back, onInstall, onOpenLink)
        } else {
            content(state)
        }
    }
}

@Composable
private fun ActionsReviewPage(
    viewModel: ActionsBuildViewModel,
    findConflict: FindConflict,
    onBack: () -> Unit,
    onInstall: (String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    // Leaving clears the review; keep drawing it until the page has gone.
    val review = remember { viewModel.state.value.review } ?: return
    val (module, artifact, prepared, selected) = review
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }
    ScreenList(
        pageTitle = stringResource(R.string.confirm_installation),
        onBack = onBack,
        onConfirm = {
            installing = true
            scope.launch {
                val conflict = findConflict(module, artifact.source, !selected)
                if (conflict != null) viewModel.discardReview(conflict) else viewModel.takeReview()?.let { onInstall(it.toString()) }
            }
        },
        confirmLabel = stringResource(R.string.install),
        confirmEnabled = !installing,
    ) { spec ->
        item { ModuleHeader(spec, module, version = stringResource(AppR.string.wear_update_version, "${module.version} (${module.versionCode})", "${prepared.version} (${prepared.code})")) }
        if (prepared.code == module.versionCode) item { DescriptionText(spec, stringResource(R.string.actions_same_code)) }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Inventory2, artifact.source.repo, artifact.name) } }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.PlayArrow, stringResource(R.string.actions_build, artifact.run, artifact.attempt, artifact.event), artifact.title.ifBlank { artifact.source.workflow }) } }
        item { ModuleInfoCard(spec, compact = true) { InfoRow(Icons.Rounded.Commit, stringResource(R.string.actions_commit, artifact.sha.take(12)), stringResource(R.string.actions_run_created, artifact.createdAt)) } }
        item {
            val digest = artifact.digestMessage(prepared.origin)
            val origin = stringResource(R.string.actions_origin, prepared.origin)
            if (digest == R.string.actions_digest_third_party) {
                Chip(spec, origin, icon = Icons.Rounded.Warning, emphasis = ChipEmphasis.ERROR)
            } else {
                val icon = if (digest == R.string.actions_digest_verified) Icons.Rounded.VerifiedUser else Icons.Rounded.Info
                ModuleInfoCard(spec, compact = true) { InfoRow(icon, origin, stringResource(digest)) }
            }
        }
        if (artifact.digestMessage(prepared.origin) == R.string.actions_digest_third_party) {
            item { DescriptionText(spec, stringResource(R.string.actions_digest_third_party)) }
        }
        item {
            ActionButton(
                spec,
                Icons.AutoMirrored.Rounded.OpenInNew,
                stringResource(R.string.actions_run_link),
                { onOpenLink("https://github.com/${artifact.source.repo}/actions/runs/${artifact.runId}") },
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
    }
}
