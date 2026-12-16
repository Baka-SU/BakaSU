package org.bakasu.bakasu.domain

import kotlinx.serialization.Serializable

enum class Preference(val default: String, val options: List<String> = emptyList()) {
    Picker("auto", listOf("auto", "builtin", "system")),
    Link("auto", listOf("auto", "webview", "phone")),
    Shape("auto", listOf("auto", "round", "square")),
    TimeDisplay("time", listOf("time", "title", "hidden")),
    ImmersiveTime("false"),
    LongPressHaptics("true"),
    KeepScreenOn("false"),
    BlockBackKey("false"),
}

@Serializable
data class Preferences(
    val picker: String = Preference.Picker.default,
    val link: String = Preference.Link.default,
    val shape: String = Preference.Shape.default,
    val longPressHaptics: Boolean = true,
    val keepScreenOn: Boolean = false,
    val blockBackKey: Boolean = false,
    val timeDisplay: String = Preference.TimeDisplay.default,
    val immersiveTime: Boolean = false,
) {
    fun normalized() = copy(
        picker = Preference.Picker.valid(picker),
        link = Preference.Link.valid(link),
        shape = Preference.Shape.valid(shape),
        timeDisplay = Preference.TimeDisplay.valid(timeDisplay),
    )

    private fun Preference.valid(value: String) = value.takeIf { it in options } ?: default
}
