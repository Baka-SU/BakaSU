package org.bakasu.bakasu.ui.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.TemplateUiAction
import org.bakasu.bakasu.ui.viewmodel.TemplateUiEvent
import org.bakasu.bakasu.ui.viewmodel.TemplateViewModel

/** One collector handles clipboard results for both the management list and its menu. */
@Composable
fun rememberTemplateImport(viewModel: TemplateViewModel, onMessage: (String) -> Unit): () -> Unit {
    val show by rememberUpdatedState(onMessage)
    val context = LocalContext.current
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val imported = stringResource(R.string.app_profile_template_import_success)
    val emptyExport = stringResource(R.string.app_profile_template_export_empty)
    val emptyClipboard = stringResource(R.string.app_profile_template_import_empty)
    val exported = stringResource(R.string.app_profile_export_to_clipboard)
    val failed = stringResource(R.string.operation_failed)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                TemplateUiEvent.ImportCompleted -> {
                    show(imported)
                    viewModel.dispatch(TemplateUiAction.Refresh())
                }

                is TemplateUiEvent.Exported -> {
                    clipboard.setPrimaryClip(ClipData.newPlainText(exported, event.json))
                    show(exported)
                }

                TemplateUiEvent.ExportEmpty -> {
                    show(emptyExport)
                }

                is TemplateUiEvent.Error -> {
                    val message = event.message.ifBlank { failed }
                    show(message)
                }
            }
        }
    }
    return {
        val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        if (text.isNullOrEmpty()) show(emptyClipboard) else viewModel.dispatch(TemplateUiAction.Import(text))
    }
}
