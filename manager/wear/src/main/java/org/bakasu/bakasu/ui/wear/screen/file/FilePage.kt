package org.bakasu.bakasu.ui.wear.screen.file

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FilePresent
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SubdirectoryArrowLeft
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.file.fileMimeType
import org.bakasu.bakasu.data.file.matchesMimeType
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.util.ActivityResumeEffect
import org.bakasu.bakasu.ui.viewmodel.FileEvent
import org.bakasu.bakasu.ui.viewmodel.FileViewModel
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.Chip
import org.bakasu.bakasu.ui.wear.component.ChipEmphasis
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.DialogVerticalArrangement
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.FeedbackEffect
import org.bakasu.bakasu.ui.wear.component.LoadFailureContent
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScaledItem
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.dialogContentPadding
import org.bakasu.bakasu.ui.wear.component.groupGap
import org.bakasu.bakasu.ui.wear.component.rememberDialogExit
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun FilePage(
    mimeTypes: List<String>,
    saving: Boolean,
    initialName: String,
    onBack: () -> Unit,
    onPicked: (Uri) -> Unit,
) {
    val viewModel = koinViewModel<FileViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is FileEvent.Picked) onPicked(event.uri.toUri())
        }
    }
    var lastOperation by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun perform(operation: () -> Unit) {
        lastOperation = operation
        operation()
    }
    LaunchedEffect(viewModel) {
        if (viewModel.state.value.directory == null) {
            viewModel.setName(initialName)
            perform { viewModel.load(null, mimeTypes, saving) }
        }
    }
    val errorDialog = rememberCustomDialog { dismiss ->
        val close = {
            dismiss()
            viewModel.clearError()
            if (state.directory == null) onBack()
        }
        val exit = rememberDialogExit(onDismissRequest = close) {
            dismiss()
            viewModel.clearError()
            lastOperation?.invoke()
        }
        AlertDialog(
            verticalArrangement = DialogVerticalArrangement,
            contentPadding = dialogContentPadding(),
            visible = true,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            icon = { DialogIcon(Icons.Rounded.Error) },
            title = { Text(stringResource(AppR.string.wear_file_access_failed)) },
            text = { Text(state.error ?: stringResource(R.string.operation_failed)) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = exit.confirm) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(AppR.string.wear_retry))
                }
            },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = exit.cancel) },
        )
    }
    var permissionAsked by rememberSaveable { mutableStateOf(false) }
    var awaitingPermission by rememberSaveable { mutableStateOf(false) }
    var permissionFailed by remember { mutableStateOf(false) }
    fun reload() = perform { viewModel.load(state.directory?.path, mimeTypes, saving) }
    val readPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload() }
    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val app = "package:${context.packageName}".toUri()
            val opened = listOf(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app),
            ).any { runCatching { context.startActivity(it) }.isSuccess }
            if (opened) awaitingPermission = true else permissionFailed = true
        } else {
            readPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    ActivityResumeEffect {
        if (awaitingPermission) {
            awaitingPermission = false
            reload()
        }
    }
    val permissionDialog = rememberCustomDialog { dismiss ->
        val cancel = {
            dismiss()
            if (state.failed) errorDialog.show()
        }
        val exit = rememberDialogExit(onDismissRequest = cancel) {
            dismiss()
            requestStoragePermission()
        }
        AlertDialog(
            verticalArrangement = DialogVerticalArrangement,
            contentPadding = dialogContentPadding(),
            visible = true,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            icon = { DialogIcon(Icons.Rounded.Folder) },
            title = { Text(stringResource(AppR.string.wear_storage_permission_title)) },
            text = { Text(stringResource(AppR.string.wear_storage_permission_message)) },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = exit.confirm) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = exit.cancel) },
        )
    }
    LaunchedEffect(state.failed, state.storagePermissionRequired) {
        if (state.storagePermissionRequired && !permissionAsked) {
            permissionAsked = true
            permissionDialog.show()
        } else if (state.failed && !permissionDialog.isShown) {
            errorDialog.show()
        }
    }
    val failedText = stringResource(R.string.operation_failed)
    FeedbackEffect(failedText.takeIf { permissionFailed }) { permissionFailed = false }
    val directory = state.directory
    ScreenList(
        isLoading = state.loading || directory == null && !state.failed,
        onBack = onBack,
        onConfirm = if (saving && directory?.writable == true) ({ perform { viewModel.create() } }) else null,
    ) { spec ->
        item { PageHeader(spec, stringResource(AppR.string.wear_picker_mode)) }
        directory?.let {
            item {
                ScaledItem(transformationSpec = spec, content = {
                    Text(
                        it.path,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.StartEllipsis,
                    )
                })
            }
        }
        directory?.parent?.let { parent ->
            item {
                Chip(
                    spec,
                    stringResource(AppR.string.wear_parent_directory),
                    icon = Icons.Rounded.SubdirectoryArrowLeft,
                    emphasis = ChipEmphasis.HIGH,
                    onClick = { perform { viewModel.load(parent, mimeTypes, saving) } },
                )
            }
        }
        if (directory != null && directory.entries.isEmpty()) {
            item {
                EmptyState(spec, Icons.Rounded.FolderOff, stringResource(AppR.string.wear_directory_empty))
            }
        }
        items(directory?.entries.orEmpty(), key = { it.path }) { entry ->
            val mimeType = fileMimeType(entry.name)
            ActionButton(
                spec,
                icon = when {
                    entry.directory -> Icons.Rounded.Folder
                    matchesMimeType(mimeType, listOf("image/*")) -> Icons.Rounded.Image
                    mimeType == "application/zip" -> Icons.Rounded.FolderZip
                    else -> Icons.Rounded.FilePresent
                },
                label = entry.name,
                onClick = {
                    perform { if (entry.directory) viewModel.load(entry.path, mimeTypes, saving) else viewModel.select(entry.path) }
                },
                secondaryText = if (entry.directory) null else Formatter.formatShortFileSize(context, entry.size),
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
        if (saving) {
            groupGap("save-gap")
            if (directory?.writable == false) {
                item {
                    LoadFailureContent(spec, title = stringResource(AppR.string.wear_directory_save_failed))
                }
            }
            item {
                SettingsTextFieldWidget(
                    spec,
                    stringResource(AppR.string.wear_file_name),
                    state.name,
                    viewModel::setName,
                    icon = Icons.Rounded.DriveFileRenameOutline,
                )
            }
        }
    }
}
