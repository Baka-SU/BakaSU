package org.bakasu.bakasu.data.module.actions

import java.time.Instant
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.unsupportedActionsEvents
import org.json.JSONArray
import org.json.JSONObject

internal fun objects(a: JSONArray): List<JSONObject> = (0 until a.length()).map { a.getJSONObject(it) }
internal fun activeArtifact(a: JSONObject): Boolean = !a.optBoolean("expired", true) &&
    a.optString("expires_at").let { date ->
        date.isBlank() || date == "null" || runCatching { Instant.parse(date).isAfter(Instant.now()) }.getOrDefault(false)
    }
internal fun digest(a: JSONObject) = a.optString("digest").takeUnless { it == "null" }.orEmpty()

internal class ActionsUpdateFinder(private val api: ActionsMetadataApi) {
    private data class Page(val items: List<JSONObject>, val next: Boolean)
    private fun pageUrl(u: HttpUrl, n: Int) = u.newBuilder().addQueryParameter("per_page", ACTIONS_PAGE_SIZE.toString())
        .addQueryParameter("page", n.toString()).build()
    private suspend fun page(
        u: HttpUrl,
        n: Int,
        key: String? = null,
        attempt: Int? = null,
        beforeRequest: (() -> Unit)? = null,
        force: Boolean = false,
    ): Page {
        val result = api.response(pageUrl(u, n), attempt = attempt, force = force, beforeRequest = beforeRequest)
        return Page(objects(if (key == null) JSONArray(result.value) else JSONObject(result.value).getJSONArray(key)), result.next)
    }
    private suspend fun pages(
        u: HttpUrl,
        key: String? = null,
        max: Int = ACTIONS_RUN_PAGES,
        strict: Boolean = false,
        attempt: Int? = null,
        beforeRequest: (() -> Unit)? = null,
        force: Boolean = false,
    ): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        for (n in 1..max) {
            val p = page(u, n, key, attempt, beforeRequest, force)
            result += p.items
            if (!p.next) return result
        }
        if (strict) throw IncompleteActionsSearch("${key ?: "GitHub"} listing incomplete: more than ${max * ACTIONS_PAGE_SIZE} results; narrow the source")
        return result
    }
    private suspend fun json(u: HttpUrl, beforeRequest: (() -> Unit)? = null) = JSONObject(api.response(u, beforeRequest = beforeRequest).value)

    private suspend fun refreshWorkflowId(workflowUrl: HttpUrl): Long {
        api.invalidate(workflowUrl)
        return JSONObject(api.response(workflowUrl, force = true).value).getLong("id")
    }

    private suspend fun ref(s: ActionsSource, path: List<String>, name: String, tagLookup: Boolean = false): ActionsResponse {
        require(name.isNotEmpty() && name.split('/').none { it == "." || it == ".." }) { "Invalid Git reference" }
        return api.response(
            url(s.repo, *(path + name).toTypedArray()),
            expected404 = true,
            tagLookup = tagLookup,
        )
    }

    suspend fun discover(s: ActionsSource): ActionsUpdates.Discovery {
        require(s.repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) && s.repo.split('/').none { it == "." || it == ".." }) { "Enter owner/repository first" }
        val workflows = pages(url(s.repo, "actions", "workflows"), "workflows", 2).map { it.optString("path").substringAfterLast('/') }
        val refs = pages(url(s.repo, "branches"), max = 2).map { it.optString("name") }
        val artifacts = if (s.workflow.isNotBlank() && s.ref.isNotBlank()) {
            val runs = page(url(s.repo, "actions", "workflows", s.workflow, "runs").newBuilder().addQueryParameter("status", "success").addQueryParameter("branch", s.ref).build(), 1, "workflow_runs").items
            val latest = runs.firstOrNull { locallyEligible(s, it) }
            if (latest == null) emptyList() else pages(url(s.repo, "actions", "runs", latest.getLong("id").toString(), "artifacts"), "artifacts", 2, attempt = latest.optInt("run_attempt", 1)).filter(::activeArtifact).map { it.optString("name") }
        } else {
            emptyList()
        }
        api.ensureCurrent()
        return ActionsUpdates.Discovery(workflows, refs, artifacts)
    }
    private fun locallyEligible(s: ActionsSource, run: JSONObject): Boolean {
        val event = run.optString("event")
        if (event !in s.events || event in unsupportedActionsEvents || run.optString("status") != "completed" || run.optString("conclusion") != "success") return false
        val sha = run.optString("head_sha")
        val ref = run.optString("head_branch")
        if (!sha.matches(Regex("[0-9a-fA-F]{40}"))) return false
        if (!run.optJSONObject("head_repository")?.optString("full_name").equals(s.repo, true)) return false
        return ref == s.ref
    }

    private fun artifactUrl(s: ActionsSource, runId: Long) = url(s.repo, "actions", "runs", runId.toString(), "artifacts")
        .newBuilder().apply { exactArtifactName(s.artifact)?.let { addQueryParameter("name", it) } }.build()
    suspend fun artifactList(
        s: ActionsSource,
        runId: Long,
        attempt: Int,
        force: Boolean = false,
        beforeRequest: (() -> Unit)? = null,
    ): List<JSONObject> {
        val u = artifactUrl(s, runId)
        if (force) for (n in 1..ACTIONS_ARTIFACT_PAGES) api.invalidate(pageUrl(u, n), attempt)
        return pages(u, "artifacts", ACTIONS_ARTIFACT_PAGES, strict = true, attempt = attempt, beforeRequest = beforeRequest, force = force)
    }

    private fun baseline(module: InstalledModule, s: ActionsSource, repositoryId: Long, workflowId: Long, installed: JSONObject?): ActionsArtifact? = installed?.takeIf { it.optInt("code", -1) == module.versionCode && it.optString("version") == module.version }
        ?.let { runCatching { ActionsArtifact.read(it.getJSONObject("artifact")) }.getOrNull() }
        ?.takeIf { it.source.sameStream(s) && it.workflowId == workflowId && it.repositoryId == repositoryId && validCreatedAt(it.createdAt) != null }

    private suspend fun verifyBranch(s: ActionsSource) {
        require(ref(s, listOf("branches"), s.ref).status != 404) { "Branch missing or inaccessible" }
        require(ref(s, listOf("git", "ref", "tags"), s.ref, tagLookup = true).status == 404) { "Branch and tag share this name; cannot safely distinguish runs" }
    }

    private fun candidate(
        s: ActionsSource,
        repositoryId: Long,
        workflowId: Long,
        public: Boolean,
        run: JSONObject,
        a: JSONObject,
    ): ActionsArtifact {
        api.ensureCurrent()
        return ActionsArtifact(
            s, workflowId, run.getLong("id"), run.getLong("run_number"), run.optInt("run_attempt", 1),
            a.getLong("id"), a.getString("name"), run.getString("head_sha"), digest(a), run.getString("event"), public, repositoryId,
            requireNotNull(validCreatedAt(run.optString("created_at"))) { "GitHub returned an invalid run creation time" }, run.optString("display_title"),
        )
    }

    private fun eligible(s: ActionsSource, run: JSONObject, repositoryId: Long, workflowId: Long): Boolean = locallyEligible(s, run) && run.optLong("workflow_id") == workflowId &&
        run.optJSONObject("head_repository")?.optLong("id") == repositoryId &&
        run.optLong("id") > 0 && run.optLong("run_number") > 0 && run.optInt("run_attempt", 1) > 0

    private fun recentRunsUrl(s: ActionsSource, workflowId: Long) = url(s.repo, "actions", "workflows", workflowId.toString(), "runs").newBuilder()
        .addQueryParameter("status", "success").addQueryParameter("branch", s.ref).build()

    // Metadata only. Use the same cached first page for listing and subsequent selection.
    private suspend fun recentPage(s: ActionsSource): Pair<Long, List<JSONObject>> {
        val workflowUrl = url(s.repo, "actions", "workflows", s.workflow)
        var cachedWorkflow = true
        var workflowId = json(workflowUrl, beforeRequest = { cachedWorkflow = false }).getLong("id")
        val batch = try {
            page(recentRunsUrl(s, workflowId), 1, "workflow_runs")
        } catch (e: HttpError) {
            if (e.code != 404 || !cachedWorkflow) throw e
            workflowId = refreshWorkflowId(workflowUrl)
            page(recentRunsUrl(s, workflowId), 1, "workflow_runs")
        }
        return workflowId to batch.items
    }

    suspend fun recent(s: ActionsSource): List<ActionsUpdates.RecentRun> {
        s.validate()
        val repositoryId = json(url(s.repo)).getLong("id").also { require(it > 0) }
        verifyBranch(s)
        val (workflowId, runs) = recentPage(s)
        api.ensureCurrent()
        return runs.filter { eligible(s, it, repositoryId, workflowId) }
            .sortedByDescending { it.getLong("run_number") }.take(10).map {
                ActionsUpdates.RecentRun(it.getLong("id"), it.getLong("run_number"), it.optInt("run_attempt", 1), it.optString("display_title"))
            }
    }

    suspend fun select(s: ActionsSource, recent: ActionsUpdates.RecentRun?, input: String): ActionsArtifact {
        s.validate()
        val id = recent?.id ?: parseRunId(s, input)
        val repo = json(url(s.repo))
        val repositoryId = repo.getLong("id").also { require(it > 0) }
        verifyBranch(s)
        val workflowUrl = url(s.repo, "actions", "workflows", s.workflow)
        var cachedWorkflow = false
        val (initialWorkflowId, listed) = if (recent != null) {
            recentPage(s)
        } else {
            cachedWorkflow = true
            json(workflowUrl, beforeRequest = { cachedWorkflow = false }).getLong("id") to emptyList<JSONObject>()
        }
        var workflowId = initialWorkflowId
        val run = listed.firstOrNull { it.optLong("id") == id } ?: json(url(s.repo, "actions", "runs", id.toString()))
        val runWorkflowId = run.optLong("workflow_id")
        // Refresh only a cached workflow identity, and only for an otherwise eligible run.
        if (cachedWorkflow && runWorkflowId > 0 && runWorkflowId != workflowId && run.optLong("id") == id &&
            eligible(s, run, repositoryId, runWorkflowId)
        ) {
            workflowId = refreshWorkflowId(workflowUrl)
        }
        require(run.optLong("id") == id && eligible(s, run, repositoryId, workflowId)) { "Run does not match the configured workflow, branch or events, or was not successful" }
        val matches = artifactList(s, id, run.optInt("run_attempt", 1)).filter { activeArtifact(it) && glob(s.artifact, it.getString("name")) }
        require(matches.isNotEmpty()) { "No matching available artifact in selected run" }
        require(matches.size == 1) { "Multiple artifacts match; narrow the artifact pattern" }
        return candidate(s, repositoryId, workflowId, !repo.getBoolean("private"), run, matches.single())
    }

    suspend fun newest(module: InstalledModule, s: ActionsSource, installed: JSONObject?): ActionsArtifact? {
        s.validate()
        val repoInfo = json(url(s.repo))
        val public = !repoInfo.getBoolean("private")
        val repositoryId = repoInfo.getLong("id").also { require(it > 0) }
        val workflowUrl = url(s.repo, "actions", "workflows", s.workflow)
        var cachedWorkflow = true
        var workflowId = json(workflowUrl, beforeRequest = { cachedWorkflow = false }).getLong("id")
        verifyBranch(s)
        val budget = RunInvestigations()
        var recovered = false
        while (true) {
            val previous = baseline(module, s, repositoryId, workflowId, installed)
            val after = previous?.createdAt
            val runsUrl = url(s.repo, "actions", "workflows", workflowId.toString(), "runs").newBuilder()
                .addQueryParameter("status", "success").apply {
                    addQueryParameter("branch", s.ref)
                    if (after != null) addQueryParameter("created", ">=$after")
                }.build()
            var eligibleRun = false
            var expiredMatch = false
            var sameArtifact = false
            var restart = false
            for (n in 1..ACTIONS_RUN_PAGES) {
                val batch = try {
                    page(runsUrl, n, "workflow_runs")
                } catch (e: HttpError) {
                    if (e.code != 404 || recovered || !cachedWorkflow) throw e
                    workflowId = refreshWorkflowId(workflowUrl)
                    recovered = true
                    restart = true
                    break
                }
                for (run in batch.items.filter { eligible(s, it, repositoryId, workflowId) }.sortedByDescending { it.getLong("run_number") }) {
                    val number = run.getLong("run_number")
                    val attempt = run.optInt("run_attempt", 1)
                    val runId = run.getLong("id")
                    if (previous != null && !newerRun(number, attempt, previous.run, previous.attempt)) continue
                    val charge = { budget.beforeRequest(runId) }
                    eligibleRun = true
                    val named = artifactList(s, runId, attempt, beforeRequest = charge).filter { glob(s.artifact, it.getString("name")) }
                    val matches = named.filter(::activeArtifact)
                    if (named.size > matches.size) expiredMatch = true
                    if (matches.isEmpty()) continue
                    require(matches.size == 1) { "Multiple artifacts match; narrow the artifact pattern" }
                    val a = matches.single()
                    if (previous != null && a.getLong("id") == previous.id) {
                        sameArtifact = true
                        continue
                    }
                    return candidate(s, repositoryId, workflowId, public, run, a)
                }
                if (!batch.next) {
                    api.ensureCurrent()
                    if (previous != null && (!eligibleRun || sameArtifact)) return null
                    if (expiredMatch) error("Matching artifacts have expired; no available matching artifact")
                    if (!eligibleRun) error("No eligible successful workflow run")
                    error("No matching available artifact in eligible runs")
                }
                if (n == ACTIONS_RUN_PAGES) throw IncompleteActionsSearch("Search limit reached: examined ${ACTIONS_RUN_PAGES * ACTIONS_PAGE_SIZE} workflow runs; no qualifying artifact found in that range")
            }
            check(restart)
        }
    }
}

internal fun parseRunId(s: ActionsSource, input: String): Long {
    val text = input.trim()
    val id = if (text.matches(Regex("[0-9]+"))) {
        text.toLongOrNull()
    } else {
        val u = text.toHttpUrlOrNull()
        val parts = u?.pathSegments.orEmpty().let { if (it.lastOrNull() == "") it.dropLast(1) else it }
        val validPath = parts.size == 5 || (
            parts.size == 7 && parts[5] in setOf("job", "attempts") &&
                parts[6].matches(Regex("[0-9]+")) && parts[6].toLongOrNull()?.let { it > 0 } == true
            )
        require(
            u != null && u.isHttps && u.host == "github.com" && u.port == 443 &&
                u.username.isEmpty() && u.password.isEmpty() && validPath &&
                parts.take(2).joinToString("/").equals(s.repo, true) && parts.subList(2, 4) == listOf("actions", "runs"),
        ) {
            "Enter a run ID or GitHub Actions run URL for the configured repository"
        }
        require(parts.getOrNull(5) != "attempts") { "Attempt-specific URLs are not supported; use the run URL to select its latest attempt" }
        parts[4].takeIf { it.matches(Regex("[0-9]+")) }?.toLongOrNull()
    }
    return requireNotNull(id?.takeIf { it > 0 }) { "Invalid GitHub Actions run ID" }
}
