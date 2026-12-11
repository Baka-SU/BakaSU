package org.bakasu.bakasu.ui.wear.component

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ManagerUpdateChannel
import org.bakasu.bakasu.domain.model.ManagerUpdateInfo
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.bakasu.bakasu.domain.usecase.EnqueueManagerUpdateUseCase
import org.bakasu.bakasu.ui.component.DialogHandle
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.koin.compose.koinInject

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

/** Opens update details on request and enqueues the download after confirmation. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberWearManagerUpdateDialog(update: ManagerUpdateInfo?): DialogHandle {
    val toast = LocalWearToast.current
    val enqueue = koinInject<EnqueueManagerUpdateUseCase>()
    val current by rememberUpdatedState(update)
    val deniedText = stringResource(R.string.notification_permission_denied)
    // Download notifications require permission on Android 13+.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            current?.let(enqueue::invoke)
        } else {
            toast.show(deniedText)
        }
    }
    fun download(info: ManagerUpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enqueue(info)
        }
    }
    return rememberCustomDialog { dismiss ->
        val info = current ?: return@rememberCustomDialog
        val stable = info.channel == ManagerUpdateChannel.STABLE
        val details = stringResource(R.string.manager_update_details, info.versionName, info.versionCode, info.abi)
        var reading by rememberSaveable { mutableStateOf(false) }
        if (reading) {
            Dialog(onDismissRequest = { reading = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                WearBackground {
                    WearSwipeToDismissBox(onDismissed = { reading = false }) { isBackground ->
                        if (!isBackground) {
                            WearDocumentPage(
                                title = stringResource(R.string.module_changelog),
                                document = ModuleReadme(info.changelog, "https://appassets.androidplatform.net/"),
                                emptyText = stringResource(org.bakasu.bakasu.wear.R.string.wear_update_changelog_unavailable),
                                onBack = { reading = false },
                            )
                        }
                    }
                }
            }
            return@rememberCustomDialog
        }
        AlertDialog(
            transformationSpec = rememberTransformationSpec(),
            verticalArrangement = WearDialogVerticalArrangement,
            contentPadding = wearDialogContentPadding(),
            visible = true,
            onDismissRequest = dismiss,
            icon = { WearDialogIcon(Icons.Rounded.SystemUpdateAlt) },
            title = { Text(stringResource(if (stable) R.string.manager_update_stable else R.string.manager_update_beta)) },
            text = {
                Text(
                    stringResource(
                        if (stable) R.string.new_version_available else R.string.beta_version_available,
                        info.versionCode,
                    ),
                )
            },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = {
                    dismiss()
                    download(info)
                })
            },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = dismiss) },
        ) {
            // Extra items do not take the centered alignment of the title and text slots, so they set it.
            item { Text(details, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
            item {
                WearActionButton(
                    rememberTransformationSpec(),
                    Icons.Rounded.Article,
                    stringResource(R.string.module_changelog),
                    { reading = true },
                    enabled = info.changelog.isNotBlank(),
                )
            }
        }
    }
}
