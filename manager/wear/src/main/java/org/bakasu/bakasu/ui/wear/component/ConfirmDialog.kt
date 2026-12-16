package org.bakasu.bakasu.ui.wear.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.util.lerp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch
import org.bakasu.bakasu.ui.component.DialogHandle
import org.bakasu.bakasu.ui.component.rememberCustomDialog

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun emphasizedBodyStyle(): TextStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)

@Composable
fun rememberConfirmDialog(
    title: String,
    message: String,
    destructive: Boolean = false,
    subject: String? = null,
    icon: ImageVector = if (destructive) Icons.Rounded.Warning else Icons.Rounded.Info,
    onDismiss: () -> Unit = {},
    onConfirm: () -> Unit,
): DialogHandle = rememberCustomDialog { dismiss ->
    val exit = rememberDialogExit(
        onDismissRequest = {
            dismiss()
            onDismiss()
        },
        onConfirm = {
            dismiss()
            onConfirm()
        },
    )
    val dialogIcon: @Composable () -> Unit = {
        DialogIcon(
            icon,
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
    val confirmButton: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        AlertDialogDefaults.ConfirmButton(
            onClick = exit.confirm,
            colors = if (destructive) {
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                IconButtonDefaults.filledIconButtonColors()
            },
        )
    }
    val dismissButton: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        AlertDialogDefaults.DismissButton(onClick = exit.cancel)
    }
    if (subject == null) {
        AlertDialog(
            verticalArrangement = DialogVerticalArrangement,
            contentPadding = dialogContentPadding(),
            visible = true,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            icon = dialogIcon,
            title = { Text(title) },
            text = message.takeIf { it.isNotBlank() }?.let { { Text(it) } },
            confirmButton = confirmButton,
            dismissButton = dismissButton,
        )
    } else {
        AlertDialog(
            verticalArrangement = DialogVerticalArrangement,
            contentPadding = dialogContentPadding(),
            visible = true,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            icon = dialogIcon,
            title = { Text(title) },
            text = { Text(subject, style = emphasizedBodyStyle()) },
            confirmButton = confirmButton,
            dismissButton = dismissButton,
        ) {
            if (message.isNotBlank()) {
                item {
                    Text(
                        message,
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

internal class DialogExit(
    val modifier: Modifier,
    val isClosing: () -> Boolean,
    val confirm: () -> Unit,
    val confirmNow: () -> Unit,
    val cancel: () -> Unit,
)

@Composable
internal fun rememberDialogExit(onDismissRequest: () -> Unit, onConfirm: () -> Unit): DialogExit {
    val opacity = remember { Animatable(1f) }
    val reduceMotion = LocalReduceMotion.current
    val motion = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun close(animate: Boolean, action: () -> Unit) {
        if (closing) return
        closing = true
        if (!animate || reduceMotion) return action()
        scope.launch {
            opacity.animateTo(0f, motion)
            action()
        }
    }
    return DialogExit(
        modifier = Modifier.graphicsLayer {
            alpha = opacity.value
            scaleX = lerp(0.9f, 1f, alpha)
            scaleY = scaleX
        },
        isClosing = { closing },
        confirm = { close(animate = true, onConfirm) },
        confirmNow = { close(animate = false, onConfirm) },
        cancel = { close(animate = false, onDismissRequest) },
    )
}
