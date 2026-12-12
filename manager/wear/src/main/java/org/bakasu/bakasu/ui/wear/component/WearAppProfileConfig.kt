package org.bakasu.bakasu.ui.wear.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AppProfile
import org.bakasu.bakasu.domain.model.AppProfileMode
import org.bakasu.bakasu.domain.model.isSELinuxDomainValid
import org.bakasu.bakasu.domain.model.profileMode
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.rememberWearNavigator

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

/** Wear editor for root profile modes and fields; non-root options live in app details. */
@Composable
fun WearAppProfileConfig(
    profile: AppProfile,
    sepolicyValid: Boolean,
    onValidateSepolicy: (String) -> Unit,
    onProfileChange: (AppProfile) -> Unit,
    onManageTemplates: () -> Unit,
    onViewTemplate: (String) -> Unit,
    onBack: () -> Unit,
    templates: org.bakasu.bakasu.ui.viewmodel.TemplateUiState,
    onChooseTemplate: () -> Unit,
) {
    var draft by rememberSaveable(profile.name, profile.currentUid) { mutableStateOf(profile) }
    val updateDraft: (AppProfile) -> Unit = { draft = it }
    val rulesChanged = draft.rules != profile.rules
    LaunchedEffect(draft.rules, rulesChanged) {
        if (rulesChanged) onValidateSepolicy(draft.rules)
    }
    val validRules = !rulesChanged || sepolicyValid
    val navigator = rememberWearNavigator(onExit = onBack, initialRoute = WearRoute.ProfileFields)
    val saveLabel = stringResource(R.string.app_profile_template_save)
    WearSubNavigation(navigator) { route ->
        if (route is WearRoute.ProfileChoice) {
            WearRootProfileChoicePage(route.choice, draft, updateDraft) {
                if (navigator.top == route) navigator.back()
            }
            return@WearSubNavigation
        }
        WearList(
            onBack = onBack,
            onConfirm = { onProfileChange(draft) },
            confirmLabel = saveLabel,
            confirmIcon = Icons.Rounded.Save,
            confirmEnabled = draft != profile && isSELinuxDomainValid(draft.context) && validRules,
        ) { spec ->
            item { WearPageHeader(spec, stringResource(R.string.profile_custom)) }
            val mode = draft.profileMode()
            val templateId = draft.rootTemplate
            if (templateId != null && mode == AppProfileMode.TEMPLATE) {
                item { WearSettingsJumpPageWidget(spec, stringResource(R.string.profile_template), onChooseTemplate, icon = Icons.Rounded.Bookmarks, description = templates.templateList.firstOrNull { it.id == draft.rootTemplate }?.name ?: draft.rootTemplate) }
                item { WearSettingsJumpPageWidget(spec, stringResource(R.string.app_profile_template_view), { onViewTemplate(templateId) }, icon = Icons.Rounded.Description) }
                item { WearSettingsJumpPageWidget(spec, stringResource(R.string.manage_app_profile), onManageTemplates, icon = Icons.Rounded.Description) }
            }
            if (mode == AppProfileMode.CUSTOM) {
                WearRootProfileFields(spec, draft, updateDraft, { navigator.open(WearRoute.ProfileChoice(it)) }, sepolicyValid = validRules)
            }
        }
    }
}
