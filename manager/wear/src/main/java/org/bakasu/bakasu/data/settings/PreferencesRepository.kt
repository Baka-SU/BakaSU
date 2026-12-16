package org.bakasu.bakasu.data.settings

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.domain.Preference
import org.bakasu.bakasu.domain.Preferences

class PreferencesRepository(private val settings: AppSettingsRepository) {
    private val options = settings.group("wear_options", Preferences.serializer(), Preferences()) {
        Preferences(
            picker = this["wear_file_picker"] as? String ?: Preference.Picker.default,
            link = this["wear_link_mode"] as? String ?: Preference.Link.default,
            shape = this["wear_screen_shape"] as? String ?: Preference.Shape.default,
            longPressHaptics = (this["wear_long_press_haptics"] as? String)?.toBoolean() ?: true,
            keepScreenOn = (this["wear_keep_screen_on"] as? String).toBoolean(),
            blockBackKey = (this["wear_block_back_key"] as? String).toBoolean(),
            timeDisplay = this["wear_time_display"] as? String ?: Preference.TimeDisplay.default,
            immersiveTime = (this["wear_immersive_time"] as? String).toBoolean(),
        )
    }

    fun read(): Preferences = options.value.normalized()

    fun update(preference: Preference, value: String): Preferences = options.update {
        when (preference) {
            Preference.Picker -> it.copy(picker = value)
            Preference.Link -> it.copy(link = value)
            Preference.Shape -> it.copy(shape = value)
            Preference.TimeDisplay -> it.copy(timeDisplay = value)
            Preference.ImmersiveTime -> it.copy(immersiveTime = value.toBoolean())
            Preference.LongPressHaptics -> it.copy(longPressHaptics = value.toBoolean())
            Preference.KeepScreenOn -> it.copy(keepScreenOn = value.toBoolean())
            Preference.BlockBackKey -> it.copy(blockBackKey = value.toBoolean())
        }.normalized()
    }

    private fun history(scope: String) = settings.group("wear_search_history:$scope", ListSerializer(String.serializer()), emptyList())

    fun recent(scope: String): List<String> = history(scope).value.filter { it.isNotBlank() }.distinct().take(10)

    fun saveRecent(scope: String, queries: List<String>) {
        history(scope).update { queries }
    }
}
