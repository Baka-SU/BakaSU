package org.bakasu.bakasu.ui.companion

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.companion.BridgeActivityLaunch
import org.bakasu.bakasu.domain.model.BridgeAction
import org.bakasu.bakasu.ui.component.rememberConfirmCallback
import org.bakasu.bakasu.ui.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.theme.KernelSUTheme
import org.bakasu.bakasu.ui.viewmodel.CompanionBridgeViewModel
import org.koin.compose.viewmodel.koinViewModel

/** Internal notification/foreground entry. No payload in the Intent can authorize an operation. */
class BridgeRequestActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(BridgeActivityLaunch.REQUEST) ?: run {
            finish()
            return
        }
        setContent {
            KernelSUTheme {
                val viewModel = koinViewModel<CompanionBridgeViewModel>()
                val request by viewModel.request.collectAsStateWithLifecycle()
                val current = request?.takeIf { it.id == id }
                var remember by rememberSaveable { mutableStateOf(false) }
                var approved by rememberSaveable { mutableStateOf(false) }
                var launched by rememberSaveable { mutableStateOf(false) }
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                fun reject() {
                    viewModel.approve(id, null)
                    finish()
                }
                BackHandler { reject() }
                val dialog = rememberConfirmDialog(
                    callback = rememberConfirmCallback(
                        onConfirm = {
                            approved = true
                            viewModel.approve(id, remember)
                        },
                        onDismiss = ::reject,
                    ),
                    additionalContent = {
                        SegmentedColumn(contentPadding = PaddingValues(top = 12.dp)) {
                            item {
                                SettingsSwitchWidget(
                                    title = stringResource(R.string.wear_bridge_remember),
                                    checked = remember,
                                    onCheckedChange = { remember = it },
                                )
                            }
                        }
                    },
                )
                val code = current?.pairingCode
                val title = if (code != null) stringResource(R.string.wear_bridge_pairing_code, code) else stringResource(R.string.wear_bridge_request_title)
                val content = listOfNotNull(
                    stringResource(R.string.wear_bridge_compare_code),
                    stringResource(R.string.wear_bridge_request_from, current?.peer?.name.orEmpty()),
                    current?.action?.let { action ->
                        stringResource(
                            when (action) {
                                BridgeAction.WEBUI -> R.string.wear_bridge_request_webui
                                BridgeAction.LINK -> R.string.wear_bridge_request_link
                            },
                        )
                    },
                    if (current?.action == BridgeAction.LINK) current.value else current?.title,
                ).joinToString("\n")
                val confirm = stringResource(R.string.wear_bridge_allow_once)
                val dismiss = stringResource(R.string.cancel)
                LaunchedEffect(current, approved, title, content, confirm, dismiss) {
                    if (current == null) {
                        finish()
                        return@LaunchedEffect
                    }
                    viewModel.presented(id)
                    if (!current.requiresConfirmation && !approved) {
                        approved = true
                        viewModel.approve(id, true)
                    }
                    if (current.requiresConfirmation && !approved) {
                        dialog.showConfirm(title, content, confirm = confirm, dismiss = dismiss)
                    } else {
                        dialog.hide()
                    }
                }
                LaunchedEffect(current?.readyToOpen) {
                    if (current?.readyToOpen != true) return@LaunchedEffect
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        if (!launched) {
                            launched = true
                            viewModel.launch(id) { ready ->
                                val opened = runCatching {
                                    when (ready.action) {
                                        BridgeAction.WEBUI -> startActivity(
                                            Intent(this@BridgeRequestActivity, RemoteWebUIActivity::class.java)
                                                .putExtra(BridgeActivityLaunch.PEER, ready.peer.address)
                                                .putExtra(BridgeActivityLaunch.REQUEST, id),
                                        )

                                        BridgeAction.LINK -> startActivity(Intent(Intent.ACTION_VIEW, ready.value.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                                    }
                                }.isSuccess
                                if (!opened) BridgeActivityLaunch.failed(id)
                                opened
                            }
                            finish()
                        }
                    }
                }
                if (approved) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    ) {
                        LoadingIndicator()
                        if (code != null && !current.readyToOpen) {
                            Text(title, style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(R.string.wear_bridge_wait_for_watch))
                        }
                    }
                }
            }
        }
    }
}
