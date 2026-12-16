package org.bakasu.bakasu.ui.wear.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material3.ButtonDefaults
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AppProfile
import org.bakasu.bakasu.domain.model.AppProfileMode
import org.bakasu.bakasu.domain.model.ProfileTemplate
import org.bakasu.bakasu.domain.model.profileMode
import org.bakasu.bakasu.domain.model.withMode
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.wear.R as AppR

val AppProfileMode.labelRes: Int
    get() = when (this) {
        AppProfileMode.DEFAULT -> R.string.profile_default
        AppProfileMode.TEMPLATE -> R.string.profile_template
        AppProfileMode.CUSTOM -> R.string.profile_custom
    }

@Composable
fun AppProfileModePage(
    profile: AppProfile,
    onBack: () -> Unit,
    onChooseProfile: (AppProfile) -> Unit,
    onChooseTemplate: () -> Unit,
    onChooseCustom: () -> Unit,
) {
    val mode = profile.profileMode().labelRes
    val choices = listOf(R.string.profile_default, R.string.profile_template, R.string.profile_custom)
        .filter { profile.allowSu || it != R.string.profile_template }
        .map { it.toString() to stringResource(it) }

    ChoicePage(
        title = stringResource(R.string.profile),
        choices = choices,
        selected = mode.toString(),
        onBack = onBack,
    ) { value ->
        when (value.toInt()) {
            R.string.profile_template -> onChooseTemplate()
            R.string.profile_custom -> onChooseCustom()
            else -> onChooseProfile(profile.withMode(AppProfileMode.DEFAULT))
        }
    }
}

@Composable
fun AppProfileTemplateChoicePage(
    profile: AppProfile,
    templates: List<ProfileTemplate>,
    isRefreshing: Boolean,
    isLoading: Boolean,
    loadFailed: Boolean,
    onBack: () -> Unit,
    onOpenPanel: (() -> Unit)?,
    onChoose: (ProfileTemplate) -> Unit,
    onViewTemplate: (String) -> Unit,
    noMatches: Boolean = false,
    query: String = "",
    onEditSearch: (() -> Unit)? = null,
) {
    val viewTemplateLabel = stringResource(R.string.app_profile_template_view)
    ChoicePage(
        title = stringResource(R.string.profile_template),
        choices = if (isLoading) emptyList() else templates.map { it.id to it.name.ifBlank { it.id } },
        selected = profile.rootTemplate.orEmpty(),
        rowAction = { id -> IconAction(Icons.Rounded.Description, viewTemplateLabel, { onViewTemplate(id) }) },
        onBack = onBack,
        isLoading = isLoading && onEditSearch == null,
        isRefreshing = isLoading && onEditSearch != null || isRefreshing && !isLoading,
        onOpenPanel = onOpenPanel,
        hasOperationsPanel = onOpenPanel != null,

        leadingContent = { spec ->
            if (onEditSearch != null) {
                item {
                    ActionButton(
                        transformationSpec = spec,
                        icon = Icons.Rounded.Search,
                        label = query,
                        onClick = onEditSearch,
                        colors = ButtonDefaults.filledTonalButtonColors(),
                    )
                }
            }
        },
        extraContent = { spec ->
            if (loadFailed && !isLoading) {
                item {
                    LoadFailureContent(spec)
                }
            }
            if (!loadFailed && !isLoading && templates.isEmpty()) {
                item {
                    EmptyState(
                        transformationSpec = spec,
                        icon = Icons.Rounded.Description,
                        text = stringResource(if (noMatches) R.string.search_no_any_match else AppR.string.wear_template_empty),
                    )
                }
            }
        },
    ) { id ->
        templates.firstOrNull { it.id == id }?.let(onChoose)
    }
}
