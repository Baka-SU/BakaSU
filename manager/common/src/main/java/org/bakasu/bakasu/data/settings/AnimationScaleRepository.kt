package org.bakasu.bakasu.data.settings

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.domain.model.AnimationSpeed

class AnimationScaleRepository(
    application: Application,
    private val settings: AppSettingsRepository,
) {
    private val resolver = application.contentResolver

    var speed: Float
        get() = settings.platform.value.animationSpeed.takeIf { it in AnimationSpeed.range }
            ?: AnimationSpeed.Normal.multiplier
        set(value) {
            if (value !in AnimationSpeed.range || value == speed) return
            settings.platform.update { it.copy(animationSpeed = value) }
            mutableScale.value = durationScale()
        }

    private val mutableScale = MutableStateFlow(durationScale())
    val scale = mutableScale.asStateFlow()

    init {
        // The application owns this observer for the lifetime of the Compose window factory.
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    mutableScale.value = durationScale()
                }
            },
        )
    }

    private fun durationScale(): Float {
        val multiplier = speed
        if (multiplier == 0f) return 0f
        val systemScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        return (systemScale / multiplier).takeIf { it.isFinite() && it >= 0f } ?: 1f
    }
}
