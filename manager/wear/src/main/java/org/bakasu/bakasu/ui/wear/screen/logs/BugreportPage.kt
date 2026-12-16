package org.bakasu.bakasu.ui.wear.screen.logs

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.BuildConfig
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.usecase.GenerateBugreportUseCase
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.koin.compose.koinInject

@Composable
fun BugreportPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val generateBugreport = koinInject<GenerateBugreportUseCase>()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val sendLog = stringResource(R.string.send_log)
    val saved = stringResource(R.string.log_saved)
    val failed = stringResource(R.string.operation_failed)
    fun run(block: suspend () -> Unit) {
        busy = true
        result = null
        scope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                result = error.message?.let { "$failed: $it" } ?: failed
            } finally {
                busy = false
            }
        }
    }
    val exportLauncher = rememberDocumentLauncher(ActivityResultContracts.CreateDocument("application/gzip")) { uri: Uri? ->
        if (uri != null) {
            run {
                generateBugreport.exportTo(uri)
                result = saved
            }
        }
    }
    ScreenList(isLoading = busy, onBack = onBack) { spec ->
        item { PageHeader(spec, sendLog) }
        item {
            ActionButton(spec, Icons.Rounded.Save, stringResource(R.string.save_log), {
                val current = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm"))
                runCatching { exportLauncher("KernelSU_bugreport_$current.tar.gz") }.onFailure { result = failed }
            })
        }
        item {
            ActionButton(spec, Icons.Rounded.Share, sendLog, {
                run {
                    val bugreport = withContext(Dispatchers.IO) { generateBugreport() }
                    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", bugreport)
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND)
                                .putExtra(Intent.EXTRA_STREAM, uri).setDataAndType(uri, "application/gzip")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            sendLog,
                        ),
                    )
                }
            })
        }
    }
    FeedbackEffect(result) { result = null }
}
