package org.bakasu.bakasu.domain.model

import org.json.JSONArray
import org.json.JSONObject

val actionsEvents = listOf("push", "workflow_dispatch", "schedule", "workflow_run", "repository_dispatch")
val unsupportedActionsEvents = setOf("pull_request", "pull_request_target", "release")
fun defaultActionsEvents() = setOf("push", "workflow_dispatch", "schedule")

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
    fun json() = JSONObject().put("mode", mode).put("repo", repo).put("workflow", workflow)
        .put("ref", ref).put("artifact", artifact).put("inner", inner).put("events", JSONArray(events.sorted())).put("fallback", fallback)
    fun sameStream(other: ActionsSource) = mode == other.mode && repo.equals(other.repo, true) && workflow == other.workflow && ref == other.ref && artifact == other.artifact && inner == other.inner
    fun validate() {
        require(mode in setOf("default", "actions", "disabled"))
        if (mode != "actions") return
        require(repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) && repo.split('/').none { it == "." || it == ".." }) { "Use owner/repository" }
        require(workflow.matches(Regex("[A-Za-z0-9_.-]+")) && workflow !in setOf(".", "..")) { "Enter workflow filename or ID" }
        require(ref.isNotBlank() && ref.length <= 256 && artifact.isNotBlank() && artifact.length <= 256 && inner.length <= 256) { "Reference and artifact pattern are required" }
        require(events.isNotEmpty() && events.none { it in unsupportedActionsEvents } && events.all { it.matches(Regex("[a-z_]+")) }) { "Select at least one event" }
    }
    companion object {
        fun read(j: JSONObject) = ActionsSource(
            j.optString("mode", "default"),
            j.optString("repo"),
            j.optString("workflow"),
            j.optString("ref"),
            j.optString("artifact"),
            j.optString("inner"),
            j.optJSONArray("events")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: defaultActionsEvents(),
            j.optBoolean("fallback", true),
        )
    }
}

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
    val publicRepo: Boolean,
    val repositoryId: Long,
    val createdAt: String,
    val title: String = "",
) {
    fun json() = JSONObject().put("source", source.json()).put("workflowId", workflowId).put("runId", runId).put("run", run).put("attempt", attempt).put("id", id).put("name", name).put("sha", sha).put("digest", digest).put("event", event).put("public", publicRepo).put("repositoryId", repositoryId).put("createdAt", createdAt).put("title", title)
    companion object {
        fun read(j: JSONObject) = ActionsArtifact(ActionsSource.read(j.getJSONObject("source")), j.getLong("workflowId"), j.getLong("runId"), j.getLong("run"), j.getInt("attempt"), j.getLong("id"), j.getString("name"), j.getString("sha"), j.getString("digest"), j.getString("event"), j.getBoolean("public"), j.getLong("repositoryId"), j.getString("createdAt"), j.optString("title"))
    }
}
