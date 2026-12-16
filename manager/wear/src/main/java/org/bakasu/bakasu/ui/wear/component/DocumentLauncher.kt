package org.bakasu.bakasu.ui.wear.component

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.bakasu.bakasu.domain.GetPreferencesUseCase
import org.bakasu.bakasu.ui.wear.FilePickerActivity
import org.bakasu.bakasu.wear.R
import org.koin.compose.koinInject

private val documentActions = setOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_GET_CONTENT)

@Composable
internal fun <I, O> rememberDocumentLauncher(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): (I) -> Unit {
    val context = LocalContext.current
    val currentContract by rememberUpdatedState(contract)
    val launch = rememberDocumentLauncher { result -> onResult(currentContract.parseResult(result.resultCode, result.data)) }
    return remember(context, launch) { { input -> launch(currentContract.createIntent(context, input)) } }
}

@Composable
internal fun rememberDocumentLauncher(onResult: (ActivityResult) -> Unit): (Intent) -> Unit {
    val context = LocalContext.current
    val getPreferences = koinInject<GetPreferencesUseCase>()
    val noPicker by rememberUpdatedState(stringResource(R.string.wear_no_system_file_picker))
    val currentResult by rememberUpdatedState(onResult)
    val contract = remember { ActivityResultContracts.StartActivityForResult() }
    val launcher = rememberLauncherForActivityResult(contract, onResult)

    fun cancel() {
        makeText(context, noPicker, LENGTH_SHORT).show()
        currentResult(ActivityResult(Activity.RESULT_CANCELED, null))
    }

    return remember(context, launcher, getPreferences) {
        launch@{ request ->
            if (request.action !in documentActions) return@launch launcher.launch(request)
            val mode = getPreferences().picker
            val explicit = request.component != null || request.`package` != null
            val handler = if (explicit || mode == "builtin") {
                null
            } else {
                context.packageManager.resolveActivity(request, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.name
            }
            val available = handler != null && !handler.endsWith("DocumentsStub") && handler != FilePickerActivity::class.java.name
            val intent = when {
                explicit || available -> request
                mode == "system" -> return@launch cancel()
                else -> Intent(request).setClass(context, FilePickerActivity::class.java)
            }
            try {
                launcher.launch(intent)
            } catch (_: ActivityNotFoundException) {
                cancel()
            }
        }
    }
}
