package org.bakasu.bakasu.data.module.actions

import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsFailure
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.requireActions
import org.bakasu.bakasu.domain.model.unsupportedActionsEvents

internal fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonObject.requiredText(name: String) = requireNotNull(getValue(name).jsonPrimitive.contentOrNull)
internal fun JsonObject.requiredLong(name: String) = getValue(name).jsonPrimitive.long
internal fun JsonObject.number(name: String) = (this[name] as? JsonPrimitive)?.longOrNull ?: 0L
internal fun JsonObject.integer(name: String, default: Int) = (this[name] as? JsonPrimitive)?.intOrNull ?: default
internal fun parseObject(raw: String) = actionsJson.parseToJsonElement(raw).jsonObject

internal fun activeArtifact(a: JsonObject): Boolean = (a["expired"] as? JsonPrimitive)?.booleanOrNull == false &&
    a.text("expires_at").let { date ->
        date.isBlank() || date == "null" || runCatching { Instant.parse(date).isAfter(Instant.now()) }.getOrDefault(false)
    }
internal fun digest(a: JsonObject) = a.text("digest").takeUnless { it == "null" }.orEmpty()

internal class ActionsUpdateFinder(private val api: ActionsMetadataApi) {
    private data class Page(val items: List<JsonObject>, val next: Boolean)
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
        val body = actionsJson.parseToJsonElement(result.value)
        val entries = if (key == null) body else body.jsonObject.getValue(key)
        return Page(entries.jsonArray.map { it.jsonObject }, result.next)
    }
    private suspend fun pages(
        u: HttpUrl,
        key: String? = null,
        max: Int = ACTIONS_RUN_PAGES,
        strict: Boolean = false,
        attempt: Int? = null,
        beforeRequest: (() -> Unit)? = null,
        force: Boolean = false,
    ): List<JsonObject> {
        val result = mutableListOf<JsonObject>()
        for (n in 1..max) {
            val p = page(u, n, key, attempt, beforeRequest, force)
            result += p.items
            if (!p.next) return result
        }
        if (strict) throw IncompleteActionsSearch(R.string.actions_listing_limit, max * ACTIONS_PAGE_SIZE)
        return result
    }
    private suspend fun json(u: HttpUrl, beforeRequest: (() -> Unit)? = null) = parseObject(api.response(u, beforeRequest = beforeRequest).value)

    private suspend fun refreshWorkflowId(workflowUrl: HttpUrl): Long {
        api.invalidate(workflowUrl)
        return parseObject(api.response(workflowUrl, force = true).value).requiredLong("id")
    }

    private suspend fun ref(s: ActionsSource, path: List<String>, name: String, tagLookup: Boolean = false): ActionsResponse {
        requireActions(name.isNotEmpty() && name.split('/').none { it == "." || it == ".." }, R.string.actions_invalid_ref)
        return api.response(
            url(s.repo, *(path + name).toTypedArray()),
            expected404 = true,
            tagLookup = tagLookup,
        )
    }

    suspend fun discover(s: ActionsSource): ActionsUpdates.Discovery {
        requireActions(s.repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) && s.repo.split('/').none { it == "." || it == ".." }, R.string.actions_repo_invalid)
        val workflows = pages(url(s.repo, "actions", "workflows"), "workflows", 2).map { it.text("path").substringAfterLast('/') }
        val refs = pages(url(s.repo, "branches"), max = 2).map { it.text("name") }
        val artifacts = if (s.workflow.isNotBlank() && s.ref.isNotBlank()) {
            val runs = page(url(s.repo, "actions", "workflows", s.workflow, "runs").newBuilder().addQueryParameter("status", "success").addQueryParameter("branch", s.ref).build(), 1, "workflow_runs").items
            val latest = runs.firstOrNull { locallyEligible(s, it) }
            if (latest == null) emptyList() else pages(url(s.repo, "actions", "runs", latest.requiredLong("id").toString(), "artifacts"), "artifacts", 2, attempt = latest.integer("run_attempt", 1)).filter(::activeArtifact).map { it.text("name") }
        } else {
            emptyList()
        }
        api.ensureCurrent()
        return ActionsUpdates.Discovery(workflows, refs, artifacts)
    }
    private fun locallyEligible(s: ActionsSource, run: JsonObject): Boolean {
        val event = run.text("event")
        if (event !in s.events || event in unsupportedActionsEvents || run.text("status") != "completed" || run.text("conclusion") != "success") return false
        val sha = run.text("head_sha")
        val ref = run.text("head_branch")
        if (!sha.matches(Regex("[0-9a-fA-F]{40}"))) return false
        if (!(run["head_repository"] as? JsonObject)?.text("full_name").equals(s.repo, true)) return false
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
    ): List<JsonObject> {
        val u = artifactUrl(s, runId)
        if (force) for (n in 1..ACTIONS_ARTIFACT_PAGES) api.invalidate(pageUrl(u, n), attempt)
        return pages(u, "artifacts", ACTIONS_ARTIFACT_PAGES, strict = true, attempt = attempt, beforeRequest = beforeRequest, force = force)
    }

    private fun baseline(module: InstalledModule, s: ActionsSource, repositoryId: Long, workflowId: Long, installed: StoredBuild?): ActionsArtifact? = installed?.takeIf { it.code == module.versionCode && it.version == module.version }
        ?.artifact
        ?.takeIf { it.source.sameStream(s) && it.workflowId == workflowId && it.repositoryId == repositoryId && validCreatedAt(it.createdAt) != null }

    private suspend fun verifyBranch(s: ActionsSource) {
        requireActions(ref(s, listOf("branches"), s.ref).status != 404, R.string.actions_branch_missing)
        requireActions(ref(s, listOf("git", "ref", "tags"), s.ref, tagLookup = true).status == 404, R.string.actions_ambiguous_ref)
    }

    private fun candidate(
        s: ActionsSource,
        repositoryId: Long,
        workflowId: Long,
        public: Boolean,
        run: JsonObject,
        a: JsonObject,
    ): ActionsArtifact {
        api.ensureCurrent()
        return ActionsArtifact(
            s, workflowId, run.requiredLong("id"), run.requiredLong("run_number"), run.integer("run_attempt", 1),
            a.requiredLong("id"), a.requiredText("name"), run.requiredText("head_sha"), digest(a), run.requiredText("event"), public, repositoryId,
            validCreatedAt(run.text("created_at")) ?: throw ActionsFailure(R.string.actions_invalid_response), run.text("display_title"),
        )
    }

    private fun eligible(s: ActionsSource, run: JsonObject, repositoryId: Long, workflowId: Long): Boolean = locallyEligible(s, run) && run.number("workflow_id") == workflowId &&
        (run["head_repository"] as? JsonObject)?.number("id") == repositoryId &&
        run.number("id") > 0 && run.number("run_number") > 0 && run.integer("run_attempt", 1) > 0

    private fun recentRunsUrl(s: ActionsSource, workflowId: Long) = url(s.repo, "actions", "workflows", workflowId.toString(), "runs").newBuilder()
        .addQueryParameter("status", "success").addQueryParameter("branch", s.ref).build()

    // Metadata only. Use the same cached first page for listing and subsequent selection.
    private suspend fun recentPage(s: ActionsSource): Pair<Long, List<JsonObject>> {
        val workflowUrl = url(s.repo, "actions", "workflows", s.workflow)
        var cachedWorkflow = true
        var workflowId = json(workflowUrl, beforeRequest = { cachedWorkflow = false }).requiredLong("id")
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
        val repositoryId = json(url(s.repo)).requiredLong("id").also { require(it > 0) }
        verifyBranch(s)
        val (workflowId, runs) = recentPage(s)
        api.ensureCurrent()
        return runs.filter { eligible(s, it, repositoryId, workflowId) }
            .sortedByDescending { it.requiredLong("run_number") }.take(10).map {
                ActionsUpdates.RecentRun(it.requiredLong("id"), it.requiredLong("run_number"), it.integer("run_attempt", 1), it.text("display_title"))
            }
    }

    suspend fun select(s: ActionsSource, recent: ActionsUpdates.RecentRun?, input: String): ActionsArtifact {
        s.validate()
        val id = recent?.id ?: parseRunId(s, input)
        val repo = json(url(s.repo))
        val repositoryId = repo.requiredLong("id").also { require(it > 0) }
        verifyBranch(s)
        val workflowUrl = url(s.repo, "actions", "workflows", s.workflow)
        var cachedWorkflow = false
        val (initialWorkflowId, listed) = if (recent != null) {
            recentPage(s)
        } else {
            cachedWorkflow = true
            json(workflowUrl, beforeRequest = { cachedWorkflow = false }).requiredLong("id") to emptyList<JsonObject>()
        }
        var workflowId = initialWorkflowId
        val run = listed.firstOrNull { it.number("id") == id } ?: json(url(s.repo, "actions", "runs", id.toString()))
        val runWorkflowId = run.number("workflow_id")
        // Refresh only a cached workflow identity, and only for an otherwise eligible run.
        if (cachedWorkflow && runWorkflowId > 0 && runWorkflowId != workflowId && run.number("id") == id &&
            eligible(s, run, repositoryId, runWorkflowId)
        ) {
            workflowId = refreshWorkflowId(workflowUrl)
        }
        requireActions(run.number("id") == id && eligible(s, run, repositoryId, workflowId), R.string.actions_ineligible)
        val matches = artifactList(s, id, run.integer("run_attempt", 1)).filter { activeArtifact(it) && glob(s.artifact, it.requiredText("name")) }
        requireActions(matches.isNotEmpty(), R.string.actions_no_match_selected)
        requireActions(matches.size == 1, R.string.actions_multiple_matches)
        return candidate(s, repositoryId, workflowId, !repo.getValue("private").jsonPrimitive.boolean, run, matches.single())
    }

    suspend fun newest(module: InstalledModule, s: ActionsSource, installed: StoredBuild?): ActionsArtifact? {
        s.validate()
        val repoInfo = json(url(s.repo))
        val public = !repoInfo.getValue("private").jsonPrimitive.boolean
        val repositoryId = repoInfo.requiredLong("id").also { require(it > 0) }
        val workflowUrl = url(s.repo, "actions", "workflows", s.workflow)
        var cachedWorkflow = true
        var workflowId = json(workflowUrl, beforeRequest = { cachedWorkflow = false }).requiredLong("id")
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
                for (run in batch.items.filter { eligible(s, it, repositoryId, workflowId) }.sortedByDescending { it.requiredLong("run_number") }) {
                    val number = run.requiredLong("run_number")
                    val attempt = run.integer("run_attempt", 1)
                    val runId = run.requiredLong("id")
                    if (previous != null && !newerRun(number, attempt, previous.run, previous.attempt)) continue
                    val charge = { budget.beforeRequest(runId) }
                    eligibleRun = true
                    val named = artifactList(s, runId, attempt, beforeRequest = charge).filter { glob(s.artifact, it.requiredText("name")) }
                    val matches = named.filter(::activeArtifact)
                    if (named.size > matches.size) expiredMatch = true
                    if (matches.isEmpty()) continue
                    requireActions(matches.size == 1, R.string.actions_multiple_matches)
                    val a = matches.single()
                    if (previous != null && a.requiredLong("id") == previous.id) {
                        sameArtifact = true
                        continue
                    }
                    return candidate(s, repositoryId, workflowId, public, run, a)
                }
                if (!batch.next) {
                    api.ensureCurrent()
                    if (previous != null && (!eligibleRun || sameArtifact)) return null
                    if (expiredMatch) throw ActionsFailure(R.string.actions_expired_artifacts)
                    if (!eligibleRun) throw ActionsFailure(R.string.actions_no_runs)
                    throw ActionsFailure(R.string.actions_no_match)
                }
                if (n == ACTIONS_RUN_PAGES) throw IncompleteActionsSearch(R.string.actions_history_limit, ACTIONS_RUN_PAGES * ACTIONS_PAGE_SIZE)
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
        requireActions(
            u != null && u.isHttps && u.host == "github.com" && u.port == 443 &&
                u.username.isEmpty() && u.password.isEmpty() && validPath &&
                parts.take(2).joinToString("/").equals(s.repo, true) && parts.subList(2, 4) == listOf("actions", "runs"),
            R.string.actions_invalid_run,
        )
        requireActions(parts.getOrNull(5) != "attempts", R.string.actions_attempt_url)
        parts[4].takeIf { it.matches(Regex("[0-9]+")) }?.toLongOrNull()
    }
    return id?.takeIf { it > 0 } ?: throw ActionsFailure(R.string.actions_invalid_run)
}
