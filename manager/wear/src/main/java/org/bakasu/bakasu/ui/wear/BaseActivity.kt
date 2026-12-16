package org.bakasu.bakasu.ui.wear

import android.annotation.SuppressLint
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import org.bakasu.bakasu.domain.GetPreferencesUseCase
import org.koin.android.ext.android.inject

abstract class BaseActivity : ComponentActivity() {
    private val getPreferences: GetPreferencesUseCase by inject()

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = event.keyCode == KeyEvent.KEYCODE_BACK && getPreferences().blockBackKey || super.dispatchKeyEvent(event)
}
