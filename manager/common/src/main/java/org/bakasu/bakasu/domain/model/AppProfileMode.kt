package org.bakasu.bakasu.domain.model

enum class AppProfileMode {
    DEFAULT,
    TEMPLATE,
    CUSTOM,
}

fun AppProfile.profileMode(): AppProfileMode {
    if (!allowSu) return if (nonRootUseDefault) AppProfileMode.DEFAULT else AppProfileMode.CUSTOM
    if (rootUseDefault) return AppProfileMode.DEFAULT
    if (rootTemplate != null) return AppProfileMode.TEMPLATE
    return AppProfileMode.CUSTOM
}

fun AppProfile.withMode(mode: AppProfileMode): AppProfile {
    if (mode == AppProfileMode.TEMPLATE) return this
    if (!allowSu) return copy(nonRootUseDefault = mode == AppProfileMode.DEFAULT)
    return copy(rootUseDefault = mode == AppProfileMode.DEFAULT, rootTemplate = null)
}

fun AppProfile.withTemplate(template: ProfileTemplate): AppProfile = copy(
    rootUseDefault = false,
    rootTemplate = template.id,
    uid = template.uid,
    gid = template.gid,
    groups = template.groups,
    capabilities = template.capabilities,
    context = template.context,
    rules = template.rules.joinToString("\n"),
    namespace = template.namespace,
)
