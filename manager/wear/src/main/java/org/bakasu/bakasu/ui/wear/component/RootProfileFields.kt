package org.bakasu.bakasu.ui.wear.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.Natives
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AppProfile
import org.bakasu.bakasu.domain.model.ProfileTemplate
import org.bakasu.bakasu.domain.model.isSELinuxDomainValid
import org.bakasu.bakasu.domain.model.parseProfileId
import org.bakasu.bakasu.profile.Capabilities
import org.bakasu.bakasu.profile.Groups
import org.bakasu.bakasu.toRawFlags
import org.bakasu.bakasu.toRootProfileFlags
import org.bakasu.bakasu.ui.wear.ProfileChoiceType
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.wear.component.settings.lazySegmentedColumn
import org.bakasu.bakasu.wear.R as AppR

fun TransformingLazyColumnScope.rootProfileFields(
    spec: TransformationSpec,
    draft: AppProfile,
    onChange: (AppProfile) -> Unit,
    onOpenChoice: (ProfileChoiceType) -> Unit,
    readOnlyTemplate: ProfileTemplate? = null,
    sepolicyValid: Boolean = true,
) {
    val ids = buildList {
        if (readOnlyTemplate == null || readOnlyTemplate.hasUid) add(AppR.string.wear_uid)
        if (readOnlyTemplate == null || readOnlyTemplate.hasGid) add(AppR.string.wear_gid)
    }
    lazySegmentedColumn(ids, { it }) { field ->
        val isUid = field == AppR.string.wear_uid
        val value = if (isUid) draft.uid else draft.gid
        if (readOnlyTemplate != null) {
            ProfileValue(spec, field, value.toString())
            return@lazySegmentedColumn
        }
        RootProfileNumberField(spec, field, value) {
            onChange(if (isUid) draft.copy(uid = it, rootUseDefault = false) else draft.copy(gid = it, rootUseDefault = false))
        }
    }
    val choices = buildList {
        if (readOnlyTemplate == null || draft.groups.isNotEmpty()) add(ProfileChoiceType.Groups)
        if (readOnlyTemplate == null || draft.capabilities.isNotEmpty()) add(ProfileChoiceType.Capabilities)
        if (readOnlyTemplate == null || readOnlyTemplate.hasNamespace) add(ProfileChoiceType.Namespace)
        if (readOnlyTemplate == null || readOnlyTemplate.hasFlags && draft.flags.toRootProfileFlags().isNotEmpty()) add(ProfileChoiceType.Flags)
    }
    lazySegmentedColumn(choices, { it.label }) { choice ->
        val value = when (choice) {
            ProfileChoiceType.Groups -> draft.groups.ifEmpty { listOf(Natives.ROOT_GID) }.joinToString { gid -> Groups.entries.firstOrNull { it.gid == gid }?.display ?: gid.toString() }
            ProfileChoiceType.Capabilities -> draft.capabilities.joinToString { cap -> Capabilities.entries.firstOrNull { it.cap == cap }?.display ?: cap.toString() }
            ProfileChoiceType.Namespace -> stringResource(namespaceLabels[draft.namespace])
            ProfileChoiceType.Flags -> draft.flags.toRootProfileFlags().joinToString { it.display }
        }
        if (readOnlyTemplate != null) {
            ProfileValue(spec, choice.label, value)
            return@lazySegmentedColumn
        }
        SettingsJumpPageWidget(
            spec,
            stringResource(choice.label),
            { onOpenChoice(choice) },
            icon = profileFieldIcon(choice.label),
            description = value.ifBlank { null },
        )
    }
    if (readOnlyTemplate != null) {
        if (readOnlyTemplate.hasContext) {
            item { ProfileValue(spec, R.string.profile_selinux_context, draft.context) }
        }
        return
    }
    lazySegmentedColumn(
        listOf(R.string.profile_selinux_domain, R.string.profile_selinux_rules),
        { it: Int -> it },
        { field ->
            val isRules = field == R.string.profile_selinux_rules
            SettingsTextFieldWidget(
                spec,
                stringResource(field),
                if (isRules) draft.rules else draft.context,
                { value ->
                    onChange(
                        if (isRules) {
                            draft.copy(
                                rules = value,
                                rootUseDefault = false,
                            )
                        } else {
                            draft.copy(context = value, rootUseDefault = false)
                        },
                    )
                },
                icon = profileFieldIcon(field),
                multiline = isRules,
                keyboardType = KeyboardType.Ascii,
                isError = if (isRules) {
                    !sepolicyValid
                } else {
                    draft.context.isNotEmpty() && !isSELinuxDomainValid(
                        draft.context,
                    )
                },
            )
        },
    )
}

@Composable
fun TransformingLazyColumnItemScope.ProfileValue(spec: TransformationSpec, field: Int, value: String) {
    Chip(
        spec,
        stringResource(field),
        secondaryLabel = value,
        icon = profileFieldIcon(field),
        marqueeHeadline = true,
        marqueeSecondaryLabel = true,
    )
}

@Composable
private fun TransformingLazyColumnItemScope.RootProfileNumberField(
    spec: TransformationSpec,
    field: Int,
    value: Int,
    onChange: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        if (parseProfileId(text) != value) text = value.toString()
    }
    SettingsTextFieldWidget(spec, stringResource(field), text, { input ->
        val number = parseProfileId(input) ?: return@SettingsTextFieldWidget
        text = input
        onChange(number)
    }, icon = profileFieldIcon(field), keyboardType = KeyboardType.Number, inputTransformation = {
        if (parseProfileId(asCharSequence().toString()) == null) revertAllChanges()
    })
}

private val namespaceLabels = listOf(R.string.profile_namespace_inherited, R.string.profile_namespace_global, R.string.profile_namespace_individual)

@Composable
fun RootProfileChoicePage(
    choice: ProfileChoiceType,
    draft: AppProfile,
    onChange: (AppProfile) -> Unit,
    onBack: () -> Unit,
) {
    when (choice) {
        ProfileChoiceType.Namespace -> {
            var selected by rememberSaveable { mutableStateOf(draft.namespace.toString()) }
            ChoicePage(
                title = stringResource(choice.label),
                choices = namespaceLabels.mapIndexed { index, label -> index.toString() to stringResource(label) },
                selected = selected,
                onBack = onBack,
                onConfirm = {
                    onChange(draft.copy(namespace = selected.toInt(), rootUseDefault = false))
                    onBack()
                },
            ) { selected = it }
        }

        ProfileChoiceType.Groups, ProfileChoiceType.Capabilities, ProfileChoiceType.Flags -> {
            var groups by rememberSaveable { mutableStateOf(draft.groups.ifEmpty { listOf(Natives.ROOT_GID) }) }
            var capabilities by rememberSaveable { mutableStateOf(draft.capabilities) }
            var flags by rememberSaveable { mutableLongStateOf(draft.flags) }
            ScreenList(
                onBack = onBack,
                onConfirm = {
                    onChange(
                        when (choice) {
                            ProfileChoiceType.Groups -> draft.copy(groups = groups.ifEmpty { listOf(Natives.ROOT_GID) }, rootUseDefault = false)
                            ProfileChoiceType.Capabilities -> draft.copy(capabilities = capabilities, rootUseDefault = false)
                            else -> draft.copy(flags = flags, rootUseDefault = false)
                        },
                    )
                    onBack()
                },
            ) { spec ->
                item { PageHeader(spec, stringResource(choice.label)) }
                when (choice.label) {
                    R.string.profile_groups -> lazySegmentedColumn(Groups.entries.toList(), { it.gid }) { group ->
                        SettingsSwitchWidget(spec, group.display, group.gid in groups, { checked ->
                            groups = if (checked) groups + group.gid else groups - group.gid
                        }, enabled = group.gid in groups || groups.size < 32, secondaryLabel = group.gid.toString())
                    }

                    R.string.profile_capabilities -> lazySegmentedColumn(Capabilities.entries.toList(), { it.cap }) { cap ->
                        SettingsSwitchWidget(spec, cap.display, cap.cap in capabilities, { checked ->
                            capabilities = if (checked) capabilities + cap.cap else capabilities - cap.cap
                        })
                    }

                    R.string.profile_flags -> this@ScreenList.lazySegmentedColumn(
                        Natives.Profile.RootProfileFlag.entries.toList(),
                        { it: Natives.Profile.RootProfileFlag -> it.ordinal },
                        { flag ->
                            val selected = flags.toRootProfileFlags()
                            SettingsSwitchWidget(spec, flag.display, flag in selected, { checked ->
                                flags =
                                    (if (checked) selected + flag else selected - flag).toRawFlags()
                            }, secondaryLabel = stringResource(flag.desc))
                        },
                    )
                }
            }
        }
    }
}

fun profileFieldIcon(field: Int) = when (field) {
    R.string.app_profile_template_id, AppR.string.wear_uid, AppR.string.wear_gid -> Icons.Rounded.Numbers
    R.string.app_profile_template_name -> Icons.Rounded.Edit
    R.string.app_profile_template_description -> Icons.Rounded.Description
    R.string.module_author -> Icons.Rounded.Person
    R.string.profile_namespace -> Icons.Rounded.Storage
    R.string.profile_groups -> Icons.Rounded.Group
    R.string.profile_flags -> Icons.Rounded.Flag
    else -> Icons.Rounded.Security
}
