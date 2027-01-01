package org.bakasu.bakasu.data.module

import com.topjohnwu.superuser.io.SuFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.data.network.LocalNetworkPermissionRequiredException
import org.bakasu.bakasu.data.network.NetworkRequestRepository
import org.bakasu.bakasu.data.network.NetworkStatusRepository
import org.bakasu.bakasu.data.shell.KsuCliRepository
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.InstalledModulesState
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.domain.model.MetaModuleStatus
import org.bakasu.bakasu.domain.model.ModuleUpdateMetadata
import org.bakasu.bakasu.domain.model.actionsMessage
import org.json.JSONArray
import org.json.JSONObject

class ModuleRepository(
    private val networkStatusRepository: NetworkStatusRepository,
    private val networkRequestRepository: NetworkRequestRepository,
    private val ksuCliRepository: KsuCliRepository,
    private val device: ManagerDevice,
    private val actionsUpdates: ActionsUpdates,
) {
    private val refreshMutex = Mutex()
    private val mutableInstalledModules = MutableStateFlow(InstalledModulesState())
    val installedModules: StateFlow<InstalledModulesState> =
        mutableInstalledModules.asStateFlow()

    suspend fun refreshInstalledModules(
        manual: Boolean,
        checkUpdates: Boolean,
    ): Result<Boolean> = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            mutableInstalledModules.update { it.copy(refreshing = true) }
            runCatching {
                val previous = mutableInstalledModules.value.modules.associateBy { it.dirId }
                val pendingChecks = mutableListOf<InstalledModule>()
                val parsed = parseModules(ksuCliRepository.listModules(requireSuccess = true))
                actionsUpdates.clearMissingBaselines(parsed.mapTo(mutableSetOf()) { it.id })
                val actionsChecks = mutableSetOf<String>()
                val modules = parsed.map { module ->
                    val source = runCatching { actionsUpdates.source(module.id) }.getOrElse {
                        return@map module.copy(actionsUpdateError = it.actionsMessage(R.string.actions_source_read_error))
                    }
                    if (source.mode == "disabled") return@map module
                    if (source.mode == "actions") {
                        if (checkUpdates && !module.remove && !module.update) {
                            actionsChecks += module.dirId
                            pendingChecks += module
                        }
                        return@map module
                    }
                    if (module.remove || module.updateJson.isBlank()) return@map module
                    val old = previous[module.dirId]?.takeIf { it.id == module.id && it.updateJson == module.updateJson }
                    val changed = old == null || old.remove || old.versionCode != module.versionCode || old.update != module.update
                    if (checkUpdates && (manual || changed)) pendingChecks += module

                    val knownUpdate = old?.moduleUpdate?.takeIf { it.versionCode > module.versionCode }
                    if (knownUpdate == null) module else module.copy(moduleUpdate = knownUpdate)
                }
                val requiresMount = coroutineScope {
                    modules.map { module ->
                        async(Dispatchers.IO) {
                            val directory = "/data/adb/modules/${module.id}"
                            SuFile.open("$directory/system").exists() &&
                                !SuFile.open("$directory/skip_mount").exists() &&
                                !SuFile.open("$directory/disable").exists() &&
                                !SuFile.open("$directory/remove").exists()
                        }
                    }.awaitAll().any { it }
                }
                mutableInstalledModules.value = InstalledModulesState(
                    hasLoaded = true,
                    modules = modules,
                    refreshing = false,
                    hasModuleRequireMount = requiresMount,
                    hasMagisk = ksuCliRepository.hasMagisk(),
                    metaModuleStatus = getMetaModuleStatus(),
                )

                if (pendingChecks.isEmpty() || !networkStatusRepository.isAvailable()) return@runCatching false

                if (manual && actionsChecks.isNotEmpty()) actionsUpdates.refreshCache()
                val updateResults = coroutineScope {
                    pendingChecks.map { module ->
                        async {
                            val result = if (module.dirId in actionsChecks) {
                                runCatching { actionsUpdates.check(module) }.onFailure {
                                    if (it is CancellationException) throw it
                                }
                            } else {
                                checkUpdate(module.updateJson, module.versionCode)
                            }
                            module.dirId to result
                        }
                    }.awaitAll().toMap()
                }
                mutableInstalledModules.update { current ->
                    current.copy(
                        modules = current.modules.map { module ->
                            val result = updateResults[module.dirId] ?: return@map module
                            when {
                                result.isSuccess -> module.copy(moduleUpdate = result.getOrNull())
                                module.dirId in actionsChecks -> module.copy(actionsUpdateError = result.exceptionOrNull()?.actionsMessage(R.string.actions_update_failed))
                                else -> module
                            }
                        },
                    )
                }
                updateResults.values.any { it.exceptionOrNull() is LocalNetworkPermissionRequiredException }
            }.onFailure {
                mutableInstalledModules.update { current -> current.copy(refreshing = false) }
            }
        }
    }

    suspend fun calculateInstalledModuleSize(moduleId: String): Long = withContext(Dispatchers.IO) {
        runCatching {
            val result = ksuCliRepository.getRootShell().newJob()
                .add("/data/adb/ksu/bin/busybox du -sb /data/adb/modules/$moduleId")
                .to(ArrayList(), null)
                .exec()
            if (result.isSuccess) {
                result.out.firstOrNull()?.split('\t')?.firstOrNull()?.toLongOrNull() ?: 0L
            } else {
                0L
            }
        }.getOrDefault(0L)
    }

    fun updateCachedEnabled(moduleId: String, enabled: Boolean) {
        mutableInstalledModules.update { current ->
            current.copy(
                modules = current.modules.map { module ->
                    if (module.dirId == moduleId) module.copy(enabled = enabled) else module
                },
            )
        }
    }

    suspend fun setModuleEnabled(moduleId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { check(ksuCliRepository.toggleModule(moduleId, enabled)) }
            .onSuccess { updateCachedEnabled(moduleId, enabled) }
    }

    suspend fun setModuleRemoved(moduleId: String, removed: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(
                if (removed) {
                    ksuCliRepository.uninstallModule(moduleId)
                } else {
                    ksuCliRepository.undoUninstallModule(moduleId)
                },
            )
        }
    }

    suspend fun checkUpdate(
        url: String,
        currentVersionCode: Int,
    ): Result<ModuleUpdateMetadata?> {
        if (url.isBlank()) return Result.success(null)
        return networkRequestRepository.fetch(url, detectLocalNetworkPermission = device == ManagerDevice.MOBILE).mapCatching { body ->
            val json = JSONObject(body)
            val onlineVersionCode = json.optInt("versionCode")
            val zipUrl = json.optString("zipUrl")
            if (onlineVersionCode <= currentVersionCode || zipUrl.isBlank()) {
                null
            } else {
                ModuleUpdateMetadata(
                    zipUrl = zipUrl,
                    version = json.optString("version").replace(
                        Regex("[^a-zA-Z0-9.\\-_]"),
                        "_",
                    ),
                    changelog = json.optString("changelog"),
                    versionCode = onlineVersionCode,
                )
            }
        }
    }

    private fun parseModules(raw: String): List<InstalledModule> {
        val array = JSONArray(raw)
        return (0 until array.length()).map { index ->
            val value = array.getJSONObject(index)
            val id = value.getString("id")
            InstalledModule(
                id = id,
                name = value.optString("name"),
                author = value.optString("author", "Unknown"),
                version = value.optString("version", "Unknown"),
                versionCode = value.getIntCompat("versionCode"),
                description = value.optString("description"),
                enabled = value.getBooleanCompat("enabled"),
                update = value.getBooleanCompat("update"),
                remove = value.getBooleanCompat("remove"),
                updateJson = value.optString("updateJson"),
                hasWebUi = value.getBooleanCompat("web"),
                hasActionScript = value.getBooleanCompat("action"),
                metamodule = value.getBooleanCompat("metamodule"),
                actionIconPath = value.optString("actionIcon").takeIf(String::isNotBlank),
                webUiIconPath = value.optString("webuiIcon").takeIf(String::isNotBlank),
                dirId = value.optString("dir_id", id),
                moduleUpdate = null,
            )
        }
    }

    private fun getMetaModuleStatus(): MetaModuleStatus {
        val directory = "/data/adb/metamodule"
        return when {
            !SuFile.open("$directory/module.prop").exists() -> MetaModuleStatus.MISSING
            SuFile.open("$directory/remove").exists() -> MetaModuleStatus.REMOVED
            SuFile.open("$directory/disable").exists() -> MetaModuleStatus.DISABLED
            else -> MetaModuleStatus.ACTIVE
        }
    }
}

private fun JSONObject.getBooleanCompat(key: String, default: Boolean = false): Boolean = if (!has(key)) {
    default
} else {
    when (val value = opt(key)) {
        null -> default
        is Boolean -> value
        is String -> value.equals("true", ignoreCase = true) || value == "1"
        is Number -> value.toInt() != 0
        else -> default
    }
}

private fun JSONObject.getIntCompat(key: String, default: Int = 0): Int = if (!has(key)) {
    default
} else {
    when (val value = opt(key)) {
        null -> default
        is Number -> value.toInt()
        is String -> value.toIntOrNull() ?: default
        else -> default
    }
}
