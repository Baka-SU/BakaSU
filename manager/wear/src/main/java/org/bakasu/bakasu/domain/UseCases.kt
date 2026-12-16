package org.bakasu.bakasu.domain

import org.bakasu.bakasu.data.network.LinkRepository
import org.bakasu.bakasu.data.settings.PreferencesRepository

class GetPreferencesUseCase(private val repository: PreferencesRepository) {
    operator fun invoke() = repository.read()
}

class UpdatePreferenceUseCase(private val repository: PreferencesRepository) {
    operator fun invoke(preference: Preference, value: String) = repository.update(preference, value)
}

class GetSearchHistoryUseCase(private val repository: PreferencesRepository) {
    operator fun invoke(scope: String) = repository.recent(scope)
}

class SaveSearchHistoryUseCase(private val repository: PreferencesRepository) {
    operator fun invoke(scope: String, queries: List<String>) = repository.saveRecent(scope, queries)
}

class OpenExternalLinkUseCase(private val repository: LinkRepository) {
    operator fun invoke(url: String) = repository.openExternal(url)
}
