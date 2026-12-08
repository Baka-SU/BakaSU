package org.bakasu.bakasu.ui.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.bakasu.bakasu.domain.model.StartupState
import org.bakasu.bakasu.domain.usecase.ApplyLanguageUseCase
import org.bakasu.bakasu.domain.usecase.EnsureManagerInstalledUseCase
import org.bakasu.bakasu.domain.usecase.ObserveStartupStateUseCase
import org.bakasu.bakasu.ui.viewmodel.HomeUiAction
import org.bakasu.bakasu.ui.viewmodel.HomeViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/** Wear implementation behind the variant's stable MainActivity launcher component. */
open class WearMainActivity : WearActivity() {
    private val homeViewModel: HomeViewModel by viewModel()
    private val settingsViewModel: SettingsViewModel by viewModel()
    private val moduleViewModel: ModuleViewModel by viewModel()
    private val observeStartupState: ObserveStartupStateUseCase by inject()
    private val ensureManagerInstalled: EnsureManagerInstalledUseCase by inject()
    private val applyLanguage: ApplyLanguageUseCase by inject()
    private val intentChannel = Channel<Intent>(capacity = Channel.BUFFERED)

    override fun attachBaseContext(newBase: Context?) {
        super.attachBaseContext(newBase?.let(applyLanguage::invoke))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Compose owns the page base, including its predictive-back alpha. An opaque window
        // background would keep that base black after the Compose layer becomes transparent.
        window.setBackgroundDrawableResource(android.R.color.transparent)
        lifecycleScope.launch { ensureManagerInstalled() }
        homeViewModel.dispatch(HomeUiAction.Refresh(showIndicator = false))
        if (savedInstanceState == null) {
            intent?.let { intentChannel.trySend(it) }
        }
        val startupState = observeStartupState()
        setContent {
            WearManagerTheme(toastState) {
                when (val state = startupState.collectAsStateWithLifecycle().value) {
                    StartupState.Loading -> WearStartupStatus()
                    is StartupState.Failed -> WearStartupStatus(state.message)
                    StartupState.Ready -> WearManagerScreen(intentChannel)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        settingsViewModel.dispatch(SettingsUiAction.Initialize)
        moduleViewModel.dispatch(ModuleUiAction.ReloadSettings)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentChannel.trySend(intent)
    }
}
