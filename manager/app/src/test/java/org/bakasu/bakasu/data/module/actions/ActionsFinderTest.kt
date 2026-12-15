package org.bakasu.bakasu.data.module.actions

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class ActionsFinderTest {
    private val source = ActionsSource(
        mode = "actions",
        repo = "example/modules",
        workflow = "build.yml",
        ref = "main",
        artifact = "module-release",
    )
    private val time = "2026-01-02T00:00:00Z"
    private val sha = "a".repeat(40)
    private val module = InstalledModule(
        id = "example", name = "Example", author = "Example", version = "1.0", versionCode = 10,
        description = "", enabled = true, update = false, remove = false, updateJson = "", hasWebUi = false,
        hasActionScript = false, metamodule = false, actionIconPath = null, webUiIconPath = null, dirId = "example", moduleUpdate = null,
    )

    private fun baseline(s: ActionsSource = source) = JSONObject().put("code", module.versionCode)
        .put("version", module.version).put(
            "artifact",
            ActionsArtifact(
                s, 7, 6000, 600, 1, 51, "module-release", sha,
                "", "push", true, 42, time,
            ).json(),
        )
    private fun run(number: Long, attempt: Int = 1, ref: String = "main", event: String = "push") = JSONObject()
        .put("id", number * 10).put("workflow_id", 7).put("run_number", number).put("run_attempt", attempt).put("event", event)
        .put("status", "completed").put("conclusion", "success").put("head_sha", sha).put("head_branch", ref)
        .put("head_repository", JSONObject().put("id", 42).put("full_name", source.repo))
        .put("created_at", time).put("display_title", "Build $number")
    private fun runs(vararg values: JSONObject) = JSONObject().put("workflow_runs", JSONArray(values.toList())).toString()
    private fun artifacts(vararg ids: Long) = JSONObject().put(
        "artifacts",
        JSONArray(
            ids.map {
                JSONObject().put("id", it).put("name", "module-release").put("expired", false).put("expires_at", "2099-01-01T00:00:00Z")
            },
        ),
    ).toString()

    private class FakeApi(private val answer: (HttpUrl) -> ActionsResponse) : ActionsMetadataApi {
        val requests = mutableListOf<HttpUrl>()
        val tagLookups = mutableListOf<HttpUrl>()
        val cached = mutableMapOf<String, ActionsResponse>()
        override suspend fun response(
            u: HttpUrl,
            expected404: Boolean,
            attempt: Int?,
            tagLookup: Boolean,
            force: Boolean,
            beforeRequest: (() -> Unit)?,
        ): ActionsResponse {
            if (tagLookup) tagLookups += u
            val key = "$u#$attempt"
            if (!force) cached[key]?.let { return it }
            beforeRequest?.invoke()
            requests += u
            val result = answer(u)
            if (result.status == 404 && !expected404) throw HttpError(404, "test")
            cached[key] = result
            return result
        }
        override suspend fun invalidate(u: HttpUrl, attempt: Int?) {
            cached.remove("$u#$attempt")
        }
        override fun ensureCurrent() = Unit
    }
    private fun ok(body: String, next: Boolean = false) = ActionsResponse(body, null, 1, 200, next)
    private fun missing() = ActionsResponse("", null, 1, 404, false)
    private fun common(u: HttpUrl): ActionsResponse? = when (u.pathSegments.drop(3)) {
        emptyList<String>() -> ok("""{"id":42,"private":false}""")
        listOf("actions", "workflows", "build.yml") -> ok("""{"id":7}""")
        listOf("branches", "main") -> ok("{}")
        listOf("git", "ref", "tags", "main") -> missing()
        else -> null
    }

    @Test fun installedBuildFiltersHistoryAndRetainsReruns() = runBlocking {
        var attempt = 1
        val api = FakeApi { u ->
            common(u) ?: when (u.pathSegments.drop(3)) {
                listOf("actions", "workflows", "7", "runs") -> {
                    check(u.queryParameter("created") == ">=$time")
                    check(u.queryParameter("branch") == "main")
                    ok(runs(run(600, attempt)))
                }

                listOf("actions", "runs", "6000", "artifacts") -> {
                    check(u.queryParameter("name") == "module-release")
                    ok(artifacts(52))
                }

                else -> error("Unexpected request $u")
            }
        }
        check(ActionsUpdateFinder(api).newest(module, source, baseline()) == null)
        check(api.requests.none { it.pathSegments.last() == "artifacts" })
        attempt = 2
        api.cached.clear()
        val update = checkNotNull(ActionsUpdateFinder(api).newest(module, source, baseline()))
        check(update.id == 52L && update.run == 600L && update.attempt == 2 && update.createdAt == time)
    }

    @Test fun automaticSelectionRejectsInvalidRunIdentity() = runBlocking {
        val missingRepoId = run(705).apply { getJSONObject("head_repository").remove("id") }
        val api = FakeApi { u ->
            common(u) ?: when (u.pathSegments.drop(3)) {
                listOf("actions", "workflows", "7", "runs") -> ok(
                    runs(
                        missingRepoId,
                        run(704).put("workflow_id", 8),
                        run(703).put("id", 0),
                        run(702, attempt = 0),
                        run(701).put("run_number", 0),
                        run(600),
                    ),
                )

                listOf("actions", "runs", "6000", "artifacts") -> ok(artifacts(52))

                else -> error("Unexpected request $u")
            }
        }
        check(ActionsUpdateFinder(api).newest(module, source, null)?.id == 52L)
        check(api.requests.count { it.pathSegments.last() == "artifacts" } == 1)
    }

    @Test fun cachedInvestigationsAllowProgressAcrossRefreshes() = runBlocking {
        val api = FakeApi { u ->
            common(u) ?: when {
                u.pathSegments.last() == "runs" -> ok(runs(*(700L downTo 680L).map { run(it) }.toTypedArray()))
                u.pathSegments.last() == "artifacts" -> ok(if (u.pathSegments[u.pathSegments.lastIndex - 1] == "6850") artifacts(99) else artifacts())
                else -> error("Unexpected request $u")
            }
        }
        check(runCatching { ActionsUpdateFinder(api).newest(module, source, null) }.exceptionOrNull() is IncompleteActionsSearch)
        check(api.requests.count { it.pathSegments.last() == "artifacts" } == 10)
        val result = checkNotNull(ActionsUpdateFinder(api).newest(module, source, null))
        check(result.run == 685L && api.requests.count { it.pathSegments.last() == "artifacts" } == 16)
    }

    @Test fun branchWithEncodedSlashAndTagConflict() = runBlocking {
        val branch = "feature/test"
        val s = source.copy(ref = branch)
        var collision = false
        val api = FakeApi { u ->
            common(u) ?: when (u.pathSegments.drop(3)) {
                listOf("branches", branch) -> ok("{}")
                listOf("git", "ref", "tags", branch) -> if (collision) ok("{}") else missing()
                listOf("actions", "workflows", "7", "runs") -> ok(runs(run(600, ref = branch)))
                listOf("actions", "runs", "6000", "artifacts") -> ok(artifacts(52))
                else -> error("Unexpected request $u")
            }
        }
        check(ActionsUpdateFinder(api).newest(module, s, null)?.id == 52L)
        check(api.requests.any { "%2F" in it.encodedPath })
        check(api.tagLookups.any { it.pathSegments.drop(3) == listOf("git", "ref", "tags", branch) })
        collision = true
        api.cached.clear()
        api.requests.clear()
        check(runCatching { ActionsUpdateFinder(api).newest(module, s, null) }.exceptionOrNull()?.message?.contains("share this name") == true)
        check(api.requests.none { it.pathSegments.last() == "runs" })
    }

    @Test fun recentRunsAreMetadataOnlyAndReuseCachedPage() = runBlocking {
        val api = FakeApi { u ->
            common(u) ?: when (u.pathSegments.drop(3)) {
                listOf("actions", "workflows", "7", "runs") -> {
                    check(u.queryParameter("created") == null && u.queryParameter("branch") == "main")
                    ok(
                        runs(
                            run(700, event = "release"),
                            run(699, ref = "other"),
                            *(650L downTo 630L).map { run(it) }.toTypedArray(),
                        ),
                    )
                }

                listOf("actions", "runs", "6490", "artifacts") -> ok(artifacts(52))

                else -> error("Unexpected request $u")
            }
        }
        val finder = ActionsUpdateFinder(api)
        val recent = finder.recent(source)
        check(recent.map { it.number } == (650L downTo 641L).toList())
        check(api.requests.none { it.pathSegments.last() == "artifacts" })
        val before = api.requests.size
        check(finder.recent(source) == recent && api.requests.size == before)
        val selected = finder.select(source, recent[1], "")
        check(selected.run == 649L && selected.id == 52L)
        check(api.requests.size == before + 1 && api.requests.last().pathSegments.last() == "artifacts")
    }

    @Test fun explicitRunIdOrUrlEnforcesWorkflowAndArtifact() = runBlocking {
        val selected = run(400)
        var response = selected
        var artifactIds = longArrayOf(52)
        val api = FakeApi { u ->
            common(u) ?: when (u.pathSegments.drop(3)) {
                listOf("actions", "runs", "4000") -> ok(response.toString())
                listOf("actions", "runs", "4000", "artifacts") -> ok(artifacts(*artifactIds))
                else -> error("Unexpected request $u")
            }
        }
        val finder = ActionsUpdateFinder(api)
        check(finder.select(source, null, "4000").run == 400L)
        val before = api.requests.size
        val base = "https://github.com/example/modules/actions/runs/4000"
        for (suffix in listOf("", "/job/12345", "/job/12345?foo=bar")) {
            check(finder.select(source, null, base + suffix).id == 52L)
        }
        check(api.requests.size == before)
        for (suffix in listOf("/attempts/2", "/attempts/2/")) {
            val failure = runCatching { finder.select(source, null, base + suffix) }.exceptionOrNull()
            check(failure?.message?.startsWith("Attempt-specific URLs are not supported") == true)
        }
        for (bad in listOf(
            "0", "-4", "https://github.com/other/modules/actions/runs/4000",
            "https://evil.example/example/modules/actions/runs/4000", "$base/job/nope", "$base/attempts/0",
            "$base/job/123/extra", "$base/other/2", "$base/job", "$base/attempts/999999999999999999999",
        )) {
            check(runCatching { finder.select(source, null, bad) }.isFailure)
        }
        check(api.requests.size == before)
        response = run(400).put("workflow_id", 8)
        api.cached.clear()
        api.requests.clear()
        check(runCatching { finder.select(source, null, "4000") }.isFailure)
        check(api.requests.none { it.pathSegments.last() == "artifacts" })
        response = selected
        artifactIds = longArrayOf(52, 53)
        api.cached.clear()
        check(runCatching { finder.select(source, null, "4000") }.exceptionOrNull()?.message?.startsWith("Multiple artifacts") == true)
    }

    @Test fun emptyBranchDiscoveryDoesNotRequestRuns() = runBlocking {
        val api = FakeApi { u ->
            when (u.pathSegments.drop(3)) {
                listOf("actions", "workflows") -> ok("""{"workflows":[{"path":".github/workflows/build.yml"}]}""")
                listOf("branches") -> ok("""[{"name":"main"},{"name":"dev"}]""")
                else -> error("Unexpected request $u")
            }
        }
        val s = source.copy(ref = "")
        val discovery = ActionsUpdateFinder(api).discover(s)
        check(discovery.workflows == listOf("build.yml") && discovery.refs == listOf("main", "dev") && discovery.artifacts.isEmpty())
        check(api.requests.size == 2)
        check(runCatching { s.validate() }.isFailure)
        check(runCatching { source.copy(events = setOf("release")).validate() }.isFailure)
        check(ActionsSource().ref.isEmpty())
    }

    @Test fun staleWorkflowRecoveryAlsoWorksForRecentRuns() = runBlocking {
        var workflow = 7L
        val api = FakeApi { u ->
            when (u.pathSegments.drop(3)) {
                listOf("actions", "workflows", "build.yml") -> ok("""{"id":$workflow}""")
                listOf("actions", "workflows", "7", "runs") -> missing()
                listOf("actions", "workflows", "8", "runs") -> ok(runs(run(601).put("workflow_id", 8)))
                else -> common(u) ?: error("Unexpected request $u")
            }
        }
        // Seed old workflow metadata, then simulate deletion and recreation.
        api.response(url(source.repo, "actions", "workflows", source.workflow))
        workflow = 8
        check(ActionsUpdateFinder(api).recent(source).single().number == 601L)
        check(api.requests.count { it.pathSegments.last() == "runs" } == 2)
    }

    @Test fun explicitRunRefreshesStaleWorkflowOnlyForOtherwiseEligibleRun() = runBlocking {
        var workflow = 7L
        var response = run(400).put("workflow_id", 8)
        val workflowUrl = url(source.repo, "actions", "workflows", source.workflow)
        val api = FakeApi { u ->
            when (u.pathSegments.drop(3)) {
                listOf("actions", "workflows", "build.yml") -> ok("""{"id":$workflow}""")
                listOf("actions", "runs", "4000") -> ok(response.toString())
                listOf("actions", "runs", "4000", "artifacts") -> ok(artifacts(52))
                else -> common(u) ?: error("Unexpected request $u")
            }
        }
        val finder = ActionsUpdateFinder(api)
        api.response(workflowUrl)
        workflow = 8
        check(finder.select(source, null, "4000").workflowId == 8L)
        check(api.requests.count { it == workflowUrl } == 2)
        val before = api.requests.size
        check(finder.select(source, null, "4000").id == 52L && api.requests.size == before)

        // A different branch is rejected without refreshing the cached workflow.
        api.invalidate(url(source.repo, "actions", "runs", "4000"))
        response = run(400, ref = "other").put("workflow_id", 9)
        check(runCatching { finder.select(source, null, "4000") }.isFailure)
        check(api.requests.count { it == workflowUrl } == 2)

        // A different workflow remains rejected even after the one allowed refresh.
        api.invalidate(url(source.repo, "actions", "runs", "4000"))
        response = run(400).put("workflow_id", 9)
        val artifactRequests = api.requests.count { it.pathSegments.last() == "artifacts" }
        check(runCatching { finder.select(source, null, "4000") }.isFailure)
        check(api.requests.count { it == workflowUrl } == 3)
        check(api.requests.count { it.pathSegments.last() == "artifacts" } == artifactRequests)

        // Freshly fetched workflow metadata must not trigger a redundant refresh.
        api.cached.clear()
        api.requests.clear()
        check(runCatching { finder.select(source, null, "4000") }.isFailure)
        check(api.requests.count { it == workflowUrl } == 1)
        check(api.requests.none { it.pathSegments.last() == "artifacts" })
    }
}
