package org.bakasu.bakasu.domain.usecase

import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.domain.model.AppPreferences

class GetAppPreferencesUseCase(private val repository: AppSettingsRepository) {
    operator fun invoke(): AppPreferences = repository.app.value
}

class UpdateAppPreferencesUseCase(private val repository: AppSettingsRepository) {
    operator fun invoke(transform: (AppPreferences) -> AppPreferences): AppPreferences = repository.app.update(transform)
}
