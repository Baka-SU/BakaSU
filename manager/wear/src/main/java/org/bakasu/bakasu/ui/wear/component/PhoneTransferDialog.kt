package org.bakasu.bakasu.ui.wear.component

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OpenOnPhoneDialogDefaults
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.model.BridgeStage
import org.bakasu.bakasu.domain.model.BridgeTransfer
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.viewmodel.LinkEvent
import org.bakasu.bakasu.ui.viewmodel.LinkViewModel
import org.bakasu.bakasu.ui.wear.WebUIActivity
import org.bakasu.bakasu.wear.R as AppR

@Composable
fun PhoneTransferDialog(
    transfer: BridgeTransfer?,
    onComparison: (String, Boolean) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val comparison = transfer?.comparison
    if (comparison != null && comparison.approved != false) {
        val title = stringResource(R.string.wear_bridge_pairing_code, comparison.code)
        val dialog = if (comparison.approved == null) {
            rememberConfirmDialog(
                title = title,
                message = stringResource(R.string.wear_bridge_compare_code),
                onDismiss = { onComparison(comparison.id, false) },
                onConfirm = { onComparison(comparison.id, true) },
            )
        } else {
            rememberCustomDialog { dismiss ->
                NoticeDialog(
                    visible = true,
                    title = { Text(title) },
                    text = { Text(stringResource(R.string.wear_bridge_confirming)) },
                    confirmLabel = stringResource(R.string.cancel),
                    immediateConfirm = true,
                    onDismissRequest = {
                        dismiss()
                        onCancel()
                    },
                )
            }
        }
        LaunchedEffect(comparison.id, dialog) { dialog.show() }
        return
    }
    var shown by remember { mutableStateOf(transfer) }
    if (transfer != null) shown = transfer
    val state = shown ?: return
    val stage = state.stage
    val rejected = stage == BridgeStage.WAITING && comparison?.approved == false
    val messageResId = if (rejected) BridgeFailure.REJECTED.shortResId else state.failure?.shortResId ?: stage.resId
    val icon = state.failure?.icon ?: stage.icon
    DeviceFeedbackDialog(
        visible = transfer != null,
        onDismiss = if (stage.isPending) onCancel else onDismiss,
        message = messageResId?.let { stringResource(it) } ?: OpenOnPhoneDialogDefaults.text,
        failed = stage == BridgeStage.FAILED,
        durationMillis = stage.dialogDurationMillis ?: OpenOnPhoneDialogDefaults.DurationMillis,
    ) {
        when {
            icon != null -> Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp))
            stage.isPending -> LoadingIndicator()
            else -> OpenOnPhoneDialogDefaults.Icon()
        }
    }
}

@Composable
fun LinkHost(viewModel: LinkViewModel, onWebView: (String) -> Unit) {
    val context = LocalContext.current
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val failed = viewModel.result.collectAsStateWithLifecycle().value
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LinkEvent.WebView -> onWebView(event.url)

                is LinkEvent.WebUi -> runCatching { context.startActivity(WebUIActivity.intent(context, event.moduleId)) }
                    .onFailure { viewModel.fail() }
            }
        }
    }
    val transfer by viewModel.transfer.collectAsStateWithLifecycle()
    val permissionRequest by viewModel.permissionRequest.collectAsStateWithLifecycle()
    var launchedPermission by rememberSaveable { mutableStateOf<String?>(null) }
    val bluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        launchedPermission?.let { viewModel.answerPermission(it, granted[Manifest.permission.BLUETOOTH_CONNECT] == true) }
        launchedPermission = null
    }
    LaunchedEffect(permissionRequest, launchedPermission) {
        val request = permissionRequest ?: return@LaunchedEffect
        if (launchedPermission == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            launchedPermission = request
            val requested = buildList {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
            bluetooth.launch(requested.toTypedArray())
        }
    }
    DisposableEffect(viewModel) { onDispose { viewModel.cancel() } }
    BackHandler(loading || permissionRequest != null) { viewModel.cancel() }
    PhoneTransferDialog(
        transfer = transfer,
        onComparison = viewModel::answerComparison,
        onCancel = viewModel::cancel,
        onDismiss = viewModel::dismissTransfer,
    )
    if (loading && transfer == null && permissionRequest == null) {
        val label = stringResource(AppR.string.wear_loading)
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.35f))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            LoadingIndicator(contained = true)
        }
    }
    val failureText = stringResource(
        failed?.bridgeFailure?.linkResId
            ?: failed?.takeUnless { it.automaticLink }?.reason?.resId
            ?: R.string.wear_link_open_failed,
    )
    FeedbackEffect(
        message = failureText.takeIf { failed?.automaticLink == true },
        onShown = viewModel::dismissResult,
    )
    WatchOpenFailureDialog(failureText.takeIf { failed?.onWatch == true }, viewModel::dismissResult)
    ErrorDialog(failureText.takeIf { failed != null && !failed.automaticLink && !failed.onWatch }, viewModel::dismissResult)
}
