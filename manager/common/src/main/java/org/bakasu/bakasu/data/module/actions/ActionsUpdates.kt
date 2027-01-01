package org.bakasu.bakasu.data.module.actions

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.bakasu.bakasu.BuildConfig
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.network.HttpClientProvider
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleUpdateMetadata
import org.bakasu.bakasu.domain.model.requireActions

internal val actionsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

// Keep expected preparation failures inside the loading dialog's async child.
internal suspend fun <T> actionsPreparationResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

class ActionsUpdates(app: Application, private val httpClient: HttpClientProvider) {
    private val prefs by lazy { app.getSharedPreferences("actions_module_updates", 0) }
    private val api = GitHubActionsApi(app, httpClient)
    private val deviceAuth get() = GitHubDeviceAuth(httpClient.current())
    private val store = ActionsArtifactStore(app, api, ::source, ::saveBaseline)

    suspend fun hasToken() = api.hasToken()
    suspend fun setToken(value: String) = api.setToken(value)
    suspend fun refreshCache() = api.refreshCache()
    suspend fun isDeviceAuth() = api.isDeviceAuth()
    fun hasDeviceSignIn(): Boolean = BuildConfig.GITHUB_ACTIONS_CLIENT_ID.isNotBlank()
    suspend fun startDeviceSignIn(): DeviceCodePrompt = withContext(Dispatchers.IO) {
        deviceAuth.requestCode(BuildConfig.GITHUB_ACTIONS_CLIENT_ID)
    }

    suspend fun completeDeviceSignIn(prompt: DeviceCodePrompt) = withContext(Dispatchers.IO) {
        val credential = deviceAuth.pollToken(BuildConfig.GITHUB_ACTIONS_CLIENT_ID, prompt)
        api.setCredential(credential)
    }

    fun source(id: String): ActionsSource = prefs.getString("source:$id", null)?.let { actionsJson.decodeFromString<ActionsSource>(it).also { source -> source.validate() } } ?: ActionsSource()
    suspend fun saveSource(id: String, source: ActionsSource) = withContext(Dispatchers.IO) {
        source.validate()
        val edit = prefs.edit().putString("source:$id", actionsJson.encodeToString(source))
        val previous = try {
            this@ActionsUpdates.source(id)
        } catch (_: Exception) {
            null
        }
        if (previous == null || !source.sameStream(previous)) edit.remove("installed:$id")
        requireActions(edit.commit(), R.string.actions_save_failed)
    }

    private fun installed(id: String): StoredBuild? = prefs.getString("installed:$id", null)?.let { runCatching { actionsJson.decodeFromString<StoredBuild>(it) }.getOrNull() }
    private fun saveBaseline(id: String, value: String?) {
        val edit = prefs.edit()
        if (value == null) edit.remove("installed:$id") else edit.putString("installed:$id", value)
        requireActions(edit.commit(), R.string.actions_tracking_failed)
    }

    // Actual removal, not a reversible pending-uninstall flag.
    fun clearMissingBaselines(ids: Set<String>) {
        val stale = prefs.all.keys.filter { it.startsWith("installed:") && it.removePrefix("installed:") !in ids }
        if (stale.isNotEmpty()) prefs.edit().apply { stale.forEach { remove(it) } }.apply()
    }

    data class Discovery(val workflows: List<String>, val refs: List<String>, val artifacts: List<String>)
    suspend fun discover(source: ActionsSource): Discovery = withContext(Dispatchers.IO) {
        ActionsUpdateFinder(api.session()).discover(source)
    }

    suspend fun check(module: InstalledModule): ModuleUpdateMetadata? = withContext(Dispatchers.IO) {
        val s = source(module.id)
        if (s.mode != "actions" || module.update || module.remove) return@withContext null
        val a = ActionsUpdateFinder(api.session()).newest(module, s, installed(module.id)) ?: return@withContext null
        requireActions(source(module.id) == s, R.string.actions_state_changed)
        // All checks are metadata-only, including the first. Real module version is read on Update.
        ModuleUpdateMetadata(
            zipUrl = "",
            version = "CI-${a.run}.${a.attempt}",
            changelog = "",
            versionCode = module.versionCode,
            actionsArtifact = a,
        )
    }

    data class RecentRun(val id: Long, val number: Long, val attempt: Int, val title: String)
    data class BuildSelection(val source: ActionsSource, val recent: RecentRun? = null, val input: String = "")

    suspend fun recentRuns(moduleId: String, s: ActionsSource): List<RecentRun> = withContext(Dispatchers.IO) {
        requireActions(s.mode == "actions" && source(moduleId) == s, R.string.actions_state_changed)
        ActionsUpdateFinder(api.session()).recent(s).also { requireActions(source(moduleId) == s, R.string.actions_state_changed) }
    }

    suspend fun selectBuild(module: InstalledModule, selection: BuildSelection): ActionsArtifact = withContext(Dispatchers.IO) {
        val s = selection.source
        requireActions(s.mode == "actions" && !module.remove && !module.update && source(module.id) == s, R.string.actions_state_changed)
        ActionsUpdateFinder(api.session()).select(s, selection.recent, selection.input).also {
            requireActions(source(module.id) == s, R.string.actions_state_changed)
        }
    }

    data class Prepared(val uri: Uri, val version: String, val code: Int, val origin: String)
    suspend fun prepare(module: InstalledModule, artifact: ActionsArtifact): Prepared = withContext(Dispatchers.IO) { store.prepare(module, artifact) }
    fun releasePrepared(uri: Uri) = store.releasePrepared(uri)
    fun verifyForFlash(uri: Uri, listModules: () -> String) = store.verifyForFlash(uri, listModules)
    fun recordFlash(uri: Uri, moduleId: String?) = store.recordFlash(uri, moduleId)
}
