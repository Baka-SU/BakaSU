package org.bakasu.bakasu.ui.webui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.viewmodel.CompanionBridgeViewModel
import org.koin.compose.viewmodel.koinViewModel

/** Restores an already enabled receiver without requesting first-use consent. */
@Composable
fun PhoneBridgeReceiverHost() {
    val viewModel = koinViewModel<CompanionBridgeViewModel>()
    val confirm = rememberConfirmDialog()
    val title = stringResource(R.string.wear_bridge_receiver)
    val error by viewModel.error.collectAsStateWithLifecycle()
    val errorText = error?.let { stringResource(it.resId) }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            confirm.awaitConfirm(title, errorText)
            viewModel.clearError()
        }
    }
    LifecycleResumeEffect(Unit) {
        viewModel.resumeReceiver()
        onPauseOrDispose { }
    }
}
