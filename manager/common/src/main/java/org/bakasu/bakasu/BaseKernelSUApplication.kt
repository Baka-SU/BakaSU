package org.bakasu.bakasu

import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.bakasu.bakasu.di.appModules
import org.bakasu.bakasu.di.applicationScopeQualifier
import org.bakasu.bakasu.domain.usecase.InitializeApplicationUseCase
import org.bakasu.bakasu.domain.usecase.ObserveAnimationScaleUseCase
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.module.Module

abstract class BaseKernelSUApplication : Application() {
    protected abstract val platformModules: List<Module>

    @OptIn(InternalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = getProcessName()
            if (processName.endsWith("MagicaService")) {
                // avoid loading unnecessary thing when starting MagicaService
                return
            }
        }

        val koin = startKoin {
            androidLogger()
            androidContext(this@BaseKernelSUApplication)
            modules(appModules + platformModules)
        }.koin
        runBlocking(Dispatchers.IO) {
            koin.get<InitializeApplicationUseCase>()()
        }

        val scale = koin.get<ObserveAnimationScaleUseCase>()()
        val motionScale = object : MotionDurationScale {
            override var scaleFactor by mutableFloatStateOf(scale.value)
        }
        koin.get<CoroutineScope>(applicationScopeQualifier).launch(Dispatchers.Main.immediate) {
            scale.collect { motionScale.scaleFactor = it }
        }
        WindowRecomposerPolicy.setFactory { view ->
            view.createLifecycleAwareWindowRecomposer(motionScale)
        }
    }
}
