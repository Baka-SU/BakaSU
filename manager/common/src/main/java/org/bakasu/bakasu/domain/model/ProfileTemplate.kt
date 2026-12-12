package org.bakasu.bakasu.domain.model

import org.bakasu.bakasu.Natives
import org.bakasu.bakasu.Natives.Profile.Namespace
import org.bakasu.bakasu.Natives.Profile.RootProfileFlag

data class ProfileTemplate(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val author: String = "",
    val local: Boolean = true,
    val namespace: Int = Namespace.INHERITED.ordinal,
    val uid: Int = Natives.ROOT_UID,
    val gid: Int = Natives.ROOT_GID,
    val groups: List<Int> = emptyList(),
    val capabilities: List<Int> = emptyList(),
    val context: String = Natives.KERNEL_SU_DOMAIN,
    val rules: List<String> = emptyList(),
    val flags: List<Int> = listOf(RootProfileFlag.NO_NEW_PRIVS.ordinal),
    val hasUid: Boolean = true,
    val hasGid: Boolean = true,
    val hasNamespace: Boolean = true,
    val hasContext: Boolean = true,
    val hasFlags: Boolean = true,
)

sealed interface ProfileTemplateFailure {
    data object Empty : ProfileTemplateFailure
    data object NotFound : ProfileTemplateFailure
    data object Invalid : ProfileTemplateFailure
    data object Conflict : ProfileTemplateFailure
    data class Command(val message: String) : ProfileTemplateFailure
}

class ProfileTemplateException(val reason: ProfileTemplateFailure) : Exception()

fun isValidTemplateId(id: String) = Regex("""^([A-Za-z][A-Za-z\d_]*\.)*[A-Za-z][A-Za-z\d_]*$""").matches(id)
