package org.bakasu.bakasu.domain.model

import androidx.annotation.StringRes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.bakasu.bakasu.R

val actionsEvents = listOf("push", "workflow_dispatch", "schedule", "workflow_run", "repository_dispatch")
val unsupportedActionsEvents = setOf("pull_request", "pull_request_target", "release")
fun defaultActionsEvents() = setOf("push", "workflow_dispatch", "schedule")

enum class ActionsSourceMode(val value: String, @param:StringRes val label: Int) {
    Default("default", R.string.actions_default),
    Actions("actions", R.string.actions_mode),
    Disabled("disabled", R.string.actions_disabled),
}

@Serializable
data class ActionsSource(
    val mode: String = "default",
    val repo: String = "",
    val workflow: String = "",
    val ref: String = "",
    val artifact: String = "",
    val inner: String = "",
    val events: Set<String> = defaultActionsEvents(),
    val fallback: Boolean = true,
) {
    fun sameStream(other: ActionsSource) = mode == other.mode && repo.equals(other.repo, true) && workflow == other.workflow && ref == other.ref && artifact == other.artifact && inner == other.inner
    fun validate() {
        require(ActionsSourceMode.entries.any { it.value == mode })
        if (mode != "actions") return
        requireActions(repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) && repo.split('/').none { it == "." || it == ".." }, R.string.actions_repo_invalid)
        requireActions(workflow.matches(Regex("[A-Za-z0-9_.-]+")) && workflow !in setOf(".", ".."), R.string.actions_workflow_invalid)
        requireActions(ref.isNotBlank() && ref.length <= 256 && artifact.isNotBlank() && artifact.length <= 256 && inner.length <= 256, R.string.actions_pattern_required)
        requireActions(events.isNotEmpty() && events.none { it in unsupportedActionsEvents } && events.all { it.matches(Regex("[a-z_]+")) }, R.string.actions_events_required)
    }
}

@Serializable
data class ActionsArtifact(
    val source: ActionsSource,
    val workflowId: Long,
    val runId: Long,
    val run: Long,
    val attempt: Int,
    val id: Long,
    val name: String,
    val sha: String,
    val digest: String,
    val event: String,
    @SerialName("public") val publicRepo: Boolean,
    val repositoryId: Long,
    val createdAt: String,
    val title: String = "",
) {
    @StringRes
    fun digestMessage(origin: String): Int = when {
        digest.isNotBlank() -> R.string.actions_digest_verified
        origin == "nightly.link" -> R.string.actions_digest_third_party
        else -> R.string.actions_digest_missing
    }
}
