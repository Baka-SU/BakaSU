package org.bakasu.bakasu.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import org.bakasu.bakasu.data.AppSettingsRepository

class SettingsGroup<T : Any> internal constructor(
    private val repository: AppSettingsRepository,
    name: String,
    private val serializer: KSerializer<T>,
    private val default: T,
    private val migrate: (LegacyPreferences.() -> T)?,
) {
    private val key = stringPreferencesKey(name)
    private var cached: T? = null

    val value: T
        @Synchronized
        get() {
            cached?.let { return it }
            val preferences = repository.snapshot ?: return default
            val json = preferences[key]
            val result = when {
                json != null -> try {
                    settingsJson.decodeFromString(serializer, json)
                } catch (_: IllegalArgumentException) {
                    default
                }

                migrate != null -> {
                    val legacy = LegacyPreferences(preferences)
                    val migrated = migrate.invoke(legacy)
                    if (legacy.consumed.isNotEmpty()) {
                        repository.persist(key, settingsJson.encodeToString(serializer, migrated), legacy.consumed)
                    }
                    migrated
                }

                else -> default
            }
            cached = result
            return result
        }

    @Synchronized
    fun update(transform: (T) -> T): T {
        val current = value
        val next = transform(current)
        if (next != current) {
            repository.persist(key, settingsJson.encodeToString(serializer, next))
            cached = next
        }
        return next
    }
}

class LegacyPreferences internal constructor(private val preferences: Preferences) {
    internal val consumed = mutableSetOf<Preferences.Key<*>>()

    operator fun get(name: String): Any? {
        val key = stringPreferencesKey(name)
        val raw = preferences.asMap()[key] ?: return null
        consumed.add(key)
        return raw
    }
}

private val settingsJson = Json { ignoreUnknownKeys = true }
