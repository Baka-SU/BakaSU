package org.bakasu.bakasu.data.profile

import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.Natives
import org.bakasu.bakasu.Natives.Profile.Namespace
import org.bakasu.bakasu.Natives.Profile.RootProfileFlag
import org.bakasu.bakasu.data.network.NetworkRequestRepository
import org.bakasu.bakasu.data.network.NetworkStatusRepository
import org.bakasu.bakasu.data.shell.KsuCliRepository
import org.bakasu.bakasu.domain.model.ProfileTemplate
import org.bakasu.bakasu.domain.model.ProfileTemplateException
import org.bakasu.bakasu.domain.model.ProfileTemplateFailure
import org.bakasu.bakasu.domain.model.isValidTemplateId
import org.bakasu.bakasu.profile.Capabilities
import org.bakasu.bakasu.profile.Groups
import org.json.JSONArray
import org.json.JSONObject

class ProfileTemplateRepository(
    private val networkStatusRepository: NetworkStatusRepository,
    private val networkRequestRepository: NetworkRequestRepository,
    private val ksuCliRepository: KsuCliRepository,
) {
    private companion object {
        const val TEMPLATE_INDEX_URL = "https://kernelsu.org/templates/index.json"
        const val TEMPLATE_URL = "https://kernelsu.org/templates/%s"
    }

    private val refreshMutex = Mutex()
    private val mutableTemplates = MutableStateFlow<List<ProfileTemplate>>(emptyList())
    private val mutableRefreshing = MutableStateFlow(false)
    private val mutableOffline = MutableStateFlow(false)

    val templates: StateFlow<List<ProfileTemplate>> = mutableTemplates.asStateFlow()
    val refreshing: StateFlow<Boolean> = mutableRefreshing.asStateFlow()
    val offline: StateFlow<Boolean> = mutableOffline.asStateFlow()

    suspend fun refresh(synchronize: Boolean = false): Result<Unit> = refreshMutex.withLock {
        mutableRefreshing.value = true
        try {
            withContext(Dispatchers.IO) {
                runCatching {
                    val localIds = ksuCliRepository.listAppProfileTemplates()
                    val shouldSynchronize = localIds.isEmpty() || synchronize
                    val synchronized = !shouldSynchronize ||
                        networkStatusRepository.isAvailable() && fetchRemoteTemplates()
                    mutableOffline.value = shouldSynchronize && !synchronized
                    mutableTemplates.value = ksuCliRepository.listAppProfileTemplates()
                        .mapNotNull(::readTemplate)
                        .sortedWith(
                            compareBy(ProfileTemplate::local).reversed().then(
                                compareBy(
                                    Collator.getInstance(Locale.getDefault()),
                                    ProfileTemplate::id,
                                ),
                            ),
                        )
                }
            }
        } finally {
            mutableRefreshing.value = false
        }
    }

    suspend fun get(id: String): Result<ProfileTemplate> = withContext(Dispatchers.IO) {
        mutableTemplates.value.firstOrNull { it.id == id }
            ?.let { return@withContext Result.success(it) }
        readTemplate(id)?.let { Result.success(it) }
            ?: Result.failure(ProfileTemplateException(ProfileTemplateFailure.NotFound))
    }

    suspend fun save(template: ProfileTemplate, create: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isValidTemplateId(template.id)) {
            return@withContext Result.failure(ProfileTemplateException(ProfileTemplateFailure.Invalid))
        }
        if (create && ksuCliRepository.getAppProfileTemplate(template.id).isNotBlank()) {
            return@withContext Result.failure(ProfileTemplateException(ProfileTemplateFailure.Conflict))
        }
        if (!ksuCliRepository.setAppProfileTemplate(
                template.id,
                template.copy(local = true).toJson().toString(),
            )
        ) {
            return@withContext Result.failure(
                ProfileTemplateException(ProfileTemplateFailure.Command("save failed")),
            )
        }
        refreshLocalCache()
        Result.success(Unit)
    }

    suspend fun delete(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!ksuCliRepository.deleteAppProfileTemplate(id)) {
            Result.failure(ProfileTemplateException(ProfileTemplateFailure.Command("delete failed")))
        } else {
            refreshLocalCache()
            Result.success(Unit)
        }
    }

    suspend fun import(json: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val array = runCatching { JSONArray(json) }.getOrElse {
                JSONArray().apply { put(JSONObject(json)) }
            }
            var saved = 0
            (0 until array.length()).forEach { index ->
                val value = array.optJSONObject(index) ?: return@forEach
                val parsed = value.toTemplate() ?: return@forEach
                if (ksuCliRepository.setAppProfileTemplate(
                        parsed.id,
                        parsed.copy(local = true).toJson().toString(),
                    )
                ) {
                    saved++
                }
            }
            check(saved > 0) { "No valid templates" }
            refreshLocalCache()
        }
    }

    suspend fun export(): Result<String> = withContext(Dispatchers.IO) {
        val local = ksuCliRepository.listAppProfileTemplates()
            .mapNotNull(::readTemplate)
            .filter(ProfileTemplate::local)
        if (local.isEmpty()) {
            Result.failure(ProfileTemplateException(ProfileTemplateFailure.Empty))
        } else {
            Result.success(JSONArray(local.map { it.toJson() }).toString())
        }
    }

    private fun refreshLocalCache() {
        mutableTemplates.value =
            ksuCliRepository.listAppProfileTemplates().mapNotNull(::readTemplate)
                .sortedWith(
                    compareBy(ProfileTemplate::local).reversed().thenBy(ProfileTemplate::id),
                )
    }

    private suspend fun fetchRemoteTemplates(): Boolean = runCatching {
        val ids = networkRequestRepository.fetch(TEMPLATE_INDEX_URL)
            .mapCatching { JSONArray(it) }
            .getOrElse { return false }
        var fetchedAny = ids.length() == 0
        (0 until ids.length()).forEach { index ->
            val id = ids.optString(index)
            val body = networkRequestRepository.fetch(TEMPLATE_URL.format(id)).getOrNull()
                ?: return@forEach
            val template =
                runCatching { JSONObject(body).toTemplate() }.getOrNull() ?: return@forEach
            if (ksuCliRepository.setAppProfileTemplate(
                    id,
                    template.copy(local = false).toJson().toString(),
                )
            ) {
                fetchedAny = true
            }
        }
        fetchedAny
    }.getOrDefault(false)

    private fun readTemplate(id: String): ProfileTemplate? = runCatching {
        JSONObject(ksuCliRepository.getAppProfileTemplate(id)).toTemplate()
    }.getOrNull()

    private fun JSONObject.toTemplate(): ProfileTemplate? = runCatching {
        val namespaceName = optString("namespace")
        val domain = optString("context")
        val flagArray = optJSONArray("flags")
        ProfileTemplate(
            id = getString("id"),
            name = localeString("name"),
            description = localeString("description"),
            author = optString("author"),
            local = optBoolean("local"),
            namespace = Namespace.valueOf(namespaceName.ifBlank { Namespace.INHERITED.name }.uppercase()).ordinal,
            uid = optInt("uid", Natives.ROOT_UID),
            gid = optInt("gid", Natives.ROOT_GID),
            groups = enumOrdinals<Groups>(optJSONArray("groups")).map(Groups::gid),
            capabilities = enumOrdinals<Capabilities>(optJSONArray("capabilities")).map(Capabilities::cap),
            context = domain.ifBlank { Natives.KERNEL_SU_DOMAIN },
            rules = optJSONArray("rules").strings(),
            flags = flagArray?.let {
                enumOrdinals<RootProfileFlag>(it).map(RootProfileFlag::ordinal)
            } ?: listOf(RootProfileFlag.NO_NEW_PRIVS.ordinal),
            hasUid = !isNull("uid"),
            hasGid = !isNull("gid"),
            hasNamespace = namespaceName.isNotBlank(),
            hasContext = !isNull("context") && domain.isNotBlank(),
            hasFlags = flagArray != null,
        )
    }.getOrNull()

    private fun ProfileTemplate.toJson() = JSONObject().apply {
        put("id", id)
        put("name", name.ifBlank { id })
        put("description", description.ifBlank { id })
        if (author.isNotEmpty()) put("author", author)
        put("local", local)
        put("namespace", Namespace.entries[namespace].name)
        put("uid", uid)
        put("gid", gid)
        if (groups.isNotEmpty()) {
            put(
                "groups",
                JSONArray(Groups.entries.filter { it.gid in groups }.map { it.name }),
            )
        }
        if (capabilities.isNotEmpty()) {
            put(
                "capabilities",
                JSONArray(Capabilities.entries.filter { it.cap in capabilities }.map { it.name }),
            )
        }
        if (context.isNotEmpty()) put("context", context)
        if (rules.isNotEmpty()) put("rules", JSONArray(rules))
        put(
            "flags",
            JSONArray(RootProfileFlag.entries.filter { it.ordinal in flags }.map { it.name }),
        )
    }

    private fun JSONObject.localeString(key: String): String {
        val fallback = getString(key)
        val locale = Locale.getDefault()
        val localized = optJSONObject("locales") ?: return fallback
        return localized.optJSONObject("${locale.language}_${locale.country}")
            ?.optString(key, fallback)
            ?: localized.optJSONObject(locale.language)?.optString(key, fallback)
            ?: fallback
    }

    private inline fun <reified T : Enum<T>> enumOrdinals(array: JSONArray?): List<T> = array.strings().mapNotNull { runCatching { enumValueOf<T>(it.uppercase()) }.getOrNull() }

    private fun JSONArray?.strings(): List<String> = this?.let { array ->
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) }
    }.orEmpty()
}
