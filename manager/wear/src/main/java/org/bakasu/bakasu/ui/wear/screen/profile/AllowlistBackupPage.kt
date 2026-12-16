package org.bakasu.bakasu.ui.wear.screen.profile

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AllowlistOperationResult
import org.bakasu.bakasu.ui.util.allowlistOperationMessage
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiAction
import org.bakasu.bakasu.ui.viewmodel.SuperUserUiEvent
import org.bakasu.bakasu.ui.viewmodel.SuperUserViewModel
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.SectionHeader
import org.bakasu.bakasu.ui.wear.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.bakasu.bakasu.wear.R as AppR

@Composable
fun AllowlistBackupPage(viewModel: SuperUserViewModel, onBack: () -> Unit) {
    var restoreUri by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val failed = stringResource(R.string.operation_failed)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is SuperUserUiEvent.AllowlistOperationFinished) {
                result = context.allowlistOperationMessage(event)
            }
        }
    }
    val backupLauncher = rememberDocumentLauncher(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) viewModel.dispatch(SuperUserUiAction.BackupAllowlist(uri.toString()))
    }
    val restoreDialog = rememberConfirmDialog(
        stringResource(R.string.allowlist_restore_confirm_title),
        stringResource(R.string.allowlist_restore_confirm_message),
    ) { viewModel.dispatch(SuperUserUiAction.RestoreAllowlist(restoreUri)) }
    val restoreLauncher = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            restoreUri = uri.toString()
            restoreDialog.show()
        }
    }

    ScreenList(onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_allowlist_backup)) }
        item { SectionHeader(spec, stringResource(AppR.string.wear_allowlist)) }
        item {
            ActionButton(
                spec,
                Icons.Rounded.Save,
                stringResource(R.string.backup_allowlist),
                {
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    runCatching { backupLauncher("ksu_allowlist_backup_$timestamp.dat") }.onFailure { result = failed }
                },
                secondaryText = stringResource(AppR.string.wear_backup_allowlist_summary),
            )
        }
        item {
            ActionButton(
                spec,
                Icons.Rounded.History,
                stringResource(R.string.restore_allowlist),
                { runCatching { restoreLauncher(arrayOf("application/octet-stream")) }.onFailure { result = failed } },
                secondaryText = stringResource(AppR.string.wear_restore_allowlist_summary),
            )
        }
    }
    FeedbackEffect(result) { result = null }
}
