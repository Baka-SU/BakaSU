package org.bakasu.bakasu.ui.wear.component.settings

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.ui.wear.component.LocalWearListFocus
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText

@Composable
fun TransformingLazyColumnItemScope.WearSettingsTextFieldWidget(
    spec: TransformationSpec,
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    icon: ImageVector? = null,
    iconContent: (@Composable BoxScope.() -> Unit)? = null,
    enabled: Boolean = true,
    multiline: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    placeholder: String = "",
    errorHint: String? = null,
    isError: Boolean = errorHint != null,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val listFocus = LocalWearListFocus.current
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    WearSettingsJumpPageWidget(
        spec,
        title,
        onClick = {
            if (editing) keyboard?.show()
            editing = true
        },
        icon = icon,
        iconContent = iconContent,
        enabled = enabled,
        secondaryLabelContent = {
            val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.fillMaxWidth()) {
                if (editing && enabled) {
                    fun finishEditing() {
                        if (listFocus != null) listFocus.requestFocus() else focusManager.clearFocus()
                    }
                    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    var imeOpened by remember { mutableStateOf(false) }
                    LaunchedEffect(imeVisible, focused) {
                        if (focused && imeVisible) imeOpened = true
                        if (focused && imeOpened && !imeVisible) finishEditing()
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = !multiline,
                        maxLines = if (multiline) 4 else 1,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = color),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = keyboardType,
                            imeAction = if (multiline) ImeAction.Default else ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { finishEditing() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged {
                            if (focused && !it.isFocused) editing = false
                            focused = it.isFocused
                        }.semantics {
                            contentDescription = title
                            if (errorHint != null) error(errorHint)
                        },
                    )
                    LaunchedEffect(Unit) {
                        focus.requestFocus()
                        keyboard?.show()
                    }
                } else {
                    WearAutoMarqueeText(value.ifEmpty { placeholder }, maxLines = 2, color = color)
                }
                if (errorHint != null) Text(errorHint, color = color, style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
