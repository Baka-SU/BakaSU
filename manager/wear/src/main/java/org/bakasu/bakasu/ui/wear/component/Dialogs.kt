package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.component.rememberCustomDialog

@Composable
fun MessageDialog(
    message: String?,
    title: String,
    onDismiss: () -> Unit,
    icon: @Composable (() -> Unit)? = null,
) {
    val dialog = rememberCustomDialog { dismiss ->
        NoticeDialog(
            visible = true,
            onDismissRequest = {
                dismiss()
                onDismiss()
            },
            title = { Text(title) },
            icon = icon,
            text = { Text(message.orEmpty()) },
        )
    }
    LaunchedEffect(message) {
        if (message != null) dialog.show() else dialog.hide()
    }
}

@Composable
fun NoticeDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    icon: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmLabel: String? = null,
    confirmEnabled: Boolean = true,
    showDismissButton: Boolean = false,
    immediateConfirm: Boolean = false,
    onConfirm: () -> Unit = onDismissRequest,
) {
    val exit = key(visible) { rememberDialogExit(onDismissRequest, onConfirm) }
    val confirm = if (immediateConfirm) exit.confirmNow else exit.confirm
    val dismissButton: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            AlertDialogDefaults.DismissButton(onClick = exit.cancel)
        }
    }
    if (LocalConfiguration.current.isScreenRound) {
        AlertDialog(
            verticalArrangement = DialogVerticalArrangement,
            visible = visible,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            title = title,
            icon = icon,
            text = text,
            contentPadding = dialogContentPadding(edgeButton = true),
            edgeButton = {
                EdgeButton(
                    onClick = confirm,
                    buttonSize = EdgeButtonSize.Medium,
                    enabled = confirmEnabled,
                ) {
                    if (confirmLabel == null) {
                        AlertDialogDefaults.ConfirmIcon(this)
                        return@EdgeButton
                    }
                    Text(confirmLabel)
                }
            },
        ) {
            if (showDismissButton) item { dismissButton() }
        }
        return
    }
    val layoutDirection = LocalLayoutDirection.current
    AlertDialog(
        verticalArrangement = DialogVerticalArrangement,
        visible = visible,
        onDismissRequest = exit.cancel,
        modifier = exit.modifier,
        title = title,
        icon = icon,
        text = text,
        transformationSpec = rememberListTransformationSpec(),
        contentPadding = { isScrollable ->
            val defaults = if (icon != null) {
                AlertDialogDefaults.buttonStackWithIconContentPadding(isScrollable)
            } else {
                AlertDialogDefaults.buttonStackContentPadding(isScrollable)
            }
            PaddingValues(
                start = defaults.calculateStartPadding(layoutDirection),
                top = AlertDialogDefaults.contentPadding().calculateTopPadding(),
                end = defaults.calculateEndPadding(layoutDirection),
                bottom = 8.dp,
            )
        },
    ) {
        if (showDismissButton) item { dismissButton() }
        item { PageFooterButton(onClick = confirm, enabled = confirmEnabled, label = confirmLabel) }
    }
}

@Composable
fun ErrorDialog(message: String?, onDismiss: () -> Unit = {}) {
    MessageDialog(
        message = message,
        title = stringResource(R.string.operation_failed),
        onDismiss = onDismiss,
        icon = { DialogIcon(Icons.Rounded.Error, tint = MaterialTheme.colorScheme.error) },
    )
}
