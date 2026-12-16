package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bakasu.bakasu.domain.GetPreferencesUseCase
import org.bakasu.bakasu.domain.Preference
import org.bakasu.bakasu.domain.UpdatePreferenceUseCase

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

class PreferencesViewModel(
    getPreferences: GetPreferencesUseCase,
    private val updatePreference: UpdatePreferenceUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(getPreferences())
    val state = mutableState.asStateFlow()

    fun set(preference: Preference, value: String) {
        mutableState.value = updatePreference(preference, value)
    }

    fun set(preference: Preference, enabled: Boolean) = set(preference, enabled.toString())
}
