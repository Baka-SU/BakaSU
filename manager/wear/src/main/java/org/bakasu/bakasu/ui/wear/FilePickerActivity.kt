package org.bakasu.bakasu.ui.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import org.bakasu.bakasu.data.file.FileProvider
import org.bakasu.bakasu.ui.wear.component.TimeText
import org.bakasu.bakasu.ui.wear.screen.file.FilePage
import org.bakasu.bakasu.wear.R

class FilePickerActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saving = intent.action == Intent.ACTION_CREATE_DOCUMENT
        val mimeTypes = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.takeIf { it.isNotEmpty() }?.toList()
            ?: listOf(intent.type ?: "*/*")
        val name = intent.getStringExtra(Intent.EXTRA_TITLE).orEmpty()
        setContent {
            ManagerTheme {
                AppScaffold(
                    timeText = { TimeText(stringResource(R.string.wear_picker_mode)) },
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    FilePage(mimeTypes, saving, name, onBack = { finish() }) { uri ->
                        setResult(RESULT_OK, Intent().setData(uri))
                        finish()
                    }
                }
            }
        }
    }
}
