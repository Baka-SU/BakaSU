package org.bakasu.bakasu.ui.wear.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import org.bakasu.bakasu.ui.wear.WearProfileChoice
import org.bakasu.bakasu.ui.wear.component.settings.LazySegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsTextFieldWidget
import org.bakasu.bakasu.wear.R as WearR

/** Root profile fields in the same order as Mobile; callers own drafts and manual saving. */
@Suppress("ktlint:standard:function-naming")
fun TransformingLazyColumnScope.WearRootProfileFields(
    spec: TransformationSpec,
    draft: AppProfile,
    onChange: (AppProfile) -> Unit,
    onOpenChoice: (WearProfileChoice) -> Unit,
    readOnlyTemplate: ProfileTemplate? = null,
    sepolicyValid: Boolean = true,
) {
    val ids = buildList {
        if (readOnlyTemplate == null || readOnlyTemplate.hasUid) add(WearR.string.wear_uid)
        if (readOnlyTemplate == null || readOnlyTemplate.hasGid) add(WearR.string.wear_gid)
    }
    LazySegmentedColumn(ids, { it }) { field ->
        val isUid = field == WearR.string.wear_uid
        val value = if (isUid) draft.uid else draft.gid
        if (readOnlyTemplate != null) {
            WearProfileValue(spec, field, value.toString())
            return@LazySegmentedColumn
        }
        WearRootProfileNumberField(spec, field, value) {
            onChange(if (isUid) draft.copy(uid = it, rootUseDefault = false) else draft.copy(gid = it, rootUseDefault = false))
        }
    }
    val choices = buildList {
        if (readOnlyTemplate == null || draft.groups.isNotEmpty()) add(WearProfileChoice.Groups)
        if (readOnlyTemplate == null || draft.capabilities.isNotEmpty()) add(WearProfileChoice.Capabilities)
        if (readOnlyTemplate == null || readOnlyTemplate.hasNamespace) add(WearProfileChoice.Namespace)
        if (readOnlyTemplate == null || readOnlyTemplate.hasFlags && draft.flags.toRootProfileFlags().isNotEmpty()) add(WearProfileChoice.Flags)
    }
    LazySegmentedColumn(choices, { it.label }) { choice ->
        val value = when (choice) {
            WearProfileChoice.Groups -> draft.groups.ifEmpty { listOf(Natives.ROOT_GID) }.joinToString { gid -> Groups.entries.firstOrNull { it.gid == gid }?.display ?: gid.toString() }
            WearProfileChoice.Capabilities -> draft.capabilities.joinToString { cap -> Capabilities.entries.firstOrNull { it.cap == cap }?.display ?: cap.toString() }
            WearProfileChoice.Namespace -> stringResource(namespaceLabels[draft.namespace])
            WearProfileChoice.Flags -> draft.flags.toRootProfileFlags().joinToString { it.display }
        }
        if (readOnlyTemplate != null) {
            WearProfileValue(spec, choice.label, value)
            return@LazySegmentedColumn
        }
        WearSettingsJumpPageWidget(
            spec,
            stringResource(choice.label),
            { onOpenChoice(choice) },
            icon = wearProfileFieldIcon(choice.label),
            description = value.ifBlank { null },
        )
    }
    if (readOnlyTemplate != null) {
        if (readOnlyTemplate.hasContext) {
            item { WearProfileValue(spec, R.string.profile_selinux_context, draft.context) }
        }
        return
    }
    SegmentedColumn(listOf(R.string.profile_selinux_domain, R.string.profile_selinux_rules), { it }) { field ->
        val isRules = field == R.string.profile_selinux_rules
        WearSettingsTextFieldWidget(
            spec,
            stringResource(field),
            if (isRules) draft.rules else draft.context,
            { value ->
                onChange(
                    if (isRules) draft.copy(rules = value, rootUseDefault = false) else draft.copy(context = value, rootUseDefault = false),
                )
            },
            icon = wearProfileFieldIcon(field),
            multiline = isRules,
            keyboardType = KeyboardType.Ascii,
            isError = if (isRules) !sepolicyValid else draft.context.isNotEmpty() && !isSELinuxDomainValid(draft.context),
        )
    }
}

@Composable
internal fun TransformingLazyColumnItemScope.WearProfileValue(spec: TransformationSpec, field: Int, value: String) {
    WearChip(
        spec,
        stringResource(field),
        secondaryLabel = value,
        icon = wearProfileFieldIcon(field),
        marqueeHeadline = true,
        marqueeSecondaryLabel = true,
    )
}

@Composable
private fun TransformingLazyColumnItemScope.WearRootProfileNumberField(
    spec: TransformationSpec,
    field: Int,
    value: Int,
    onChange: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        if (parseProfileId(text) != value) text = value.toString()
    }
    WearSettingsTextFieldWidget(spec, stringResource(field), text, { input ->
        val number = parseProfileId(input) ?: return@WearSettingsTextFieldWidget
        text = input
        onChange(number)
    }, icon = wearProfileFieldIcon(field), keyboardType = KeyboardType.Number)
}

private val namespaceLabels = listOf(R.string.profile_namespace_inherited, R.string.profile_namespace_global, R.string.profile_namespace_individual)

@Composable
internal fun WearRootProfileChoicePage(
    choice: WearProfileChoice,
    draft: AppProfile,
    onChange: (AppProfile) -> Unit,
    onBack: () -> Unit,
) {
    when (choice) {
        WearProfileChoice.Namespace -> {
            var selected by rememberSaveable { mutableStateOf(draft.namespace.toString()) }
            WearChoicePage(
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

        WearProfileChoice.Groups, WearProfileChoice.Capabilities, WearProfileChoice.Flags -> {
            var groups by rememberSaveable { mutableStateOf(draft.groups.ifEmpty { listOf(Natives.ROOT_GID) }) }
            var capabilities by rememberSaveable { mutableStateOf(draft.capabilities) }
            var flags by rememberSaveable { mutableStateOf(draft.flags) }
            WearList(
                onBack = onBack,
                onConfirm = {
                    onChange(
                        when (choice) {
                            WearProfileChoice.Groups -> draft.copy(groups = groups.ifEmpty { listOf(Natives.ROOT_GID) }, rootUseDefault = false)
                            WearProfileChoice.Capabilities -> draft.copy(capabilities = capabilities, rootUseDefault = false)
                            else -> draft.copy(flags = flags, rootUseDefault = false)
                        },
                    )
                    onBack()
                },
            ) { spec ->
                item { WearPageHeader(spec, stringResource(choice.label)) }
                when (choice.label) {
                    R.string.profile_groups -> LazySegmentedColumn(Groups.entries.toList(), { it.gid }) { group ->
                        WearSettingsSwitchWidget(spec, group.display, group.gid in groups, { checked ->
                            groups = if (checked) groups + group.gid else groups - group.gid
                        }, enabled = group.gid in groups || groups.size < 32, secondaryLabel = group.gid.toString())
                    }

                    R.string.profile_capabilities -> LazySegmentedColumn(Capabilities.entries.toList(), { it.cap }) { cap ->
                        WearSettingsSwitchWidget(spec, cap.display, cap.cap in capabilities, { checked ->
                            capabilities = if (checked) capabilities + cap.cap else capabilities - cap.cap
                        })
                    }

                    R.string.profile_flags -> SegmentedColumn(Natives.Profile.RootProfileFlag.entries.toList(), { it.ordinal }) { flag ->
                        val selected = flags.toRootProfileFlags()
                        WearSettingsSwitchWidget(spec, flag.display, flag in selected, { checked ->
                            flags = (if (checked) selected + flag else selected - flag).toRawFlags()
                        }, secondaryLabel = stringResource(flag.desc))
                    }
                }
            }
        }
    }
}
