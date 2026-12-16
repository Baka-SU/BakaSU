package org.bakasu.bakasu.data.module

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.domain.model.ModulePreferences

class ModulePreferencesRepository(
    private val settings: AppSettingsRepository,
) {
    private val mutablePreferences = MutableStateFlow(settings.modules.value)
    val preferences: StateFlow<ModulePreferences> = mutablePreferences.asStateFlow()

    fun reload() {
        mutablePreferences.value = settings.modules.value
    }

    fun setSort(enabledFirst: Boolean, actionFirst: Boolean) {
        mutablePreferences.value = settings.modules.update {
            it.copy(sortEnabledFirst = enabledFirst, sortActionFirst = actionFirst)
        }
    }

    fun setShowMoreInfo(enabled: Boolean) {
        mutablePreferences.value = settings.modules.update { it.copy(showMoreModuleInfo = enabled) }
    }
}
