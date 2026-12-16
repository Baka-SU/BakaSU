package org.bakasu.bakasu.ui.wear.component.settings

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.bakasu.bakasu.ui.wear.component.AutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.LocalListFocus
import org.bakasu.bakasu.wear.R

@Composable
fun TransformingLazyColumnItemScope.SettingsTextFieldWidget(
    spec: TransformationSpec,
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    icon: ImageVector? = null,
    iconContent: (@Composable BoxScope.() -> Unit)? = null,
    enabled: Boolean = true,
    multiline: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    inputTransformation: InputTransformation? = null,
    placeholder: String = "",
    errorHint: String? = null,
    isError: Boolean = errorHint != null,
) {
    val password = keyboardType == KeyboardType.Password
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val listFocus = LocalListFocus.current
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    fun finishEditing() {
        if (listFocus != null) listFocus.requestFocus() else focusManager.clearFocus()
    }
    val field = if (editing && enabled) remember { TextFieldState(value) } else null
    if (field != null) {
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        var imeOpened by remember { mutableStateOf(false) }
        LaunchedEffect(imeVisible, focused) {
            if (focused && imeVisible) imeOpened = true
            if (focused && imeOpened && !imeVisible) finishEditing()
        }
        val currentValue by rememberUpdatedState(value)
        val updateValue by rememberUpdatedState(onValueChange)
        LaunchedEffect(value) {
            if (field.text.toString() != value) field.setTextAndPlaceCursorAtEnd(value)
        }
        LaunchedEffect(field) {
            snapshotFlow { field.text.toString() }.collect {
                if (it != currentValue) updateValue(it)
            }
        }
        LaunchedEffect(Unit) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    SettingsJumpPageWidget(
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
                if (field != null) {
                    val fieldModifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged {
                        if (focused && !it.isFocused) editing = false
                        focused = it.isFocused
                    }.semantics {
                        contentDescription = title
                        if (errorHint != null) error(errorHint)
                    }
                    val style = MaterialTheme.typography.bodySmall.copy(color = color)
                    val cursor = SolidColor(MaterialTheme.colorScheme.primary)
                    if (password) {
                        BasicSecureTextField(
                            state = field,
                            modifier = fieldModifier,
                            inputTransformation = inputTransformation,
                            textStyle = style,
                            cursorBrush = cursor,
                            textObfuscationMode = TextObfuscationMode.Hidden,
                            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                            onKeyboardAction = { finishEditing() },
                        )
                    } else {
                        BasicTextField(
                            state = field,
                            modifier = fieldModifier,
                            inputTransformation = inputTransformation,
                            lineLimits = if (multiline) TextFieldLineLimits.MultiLine(maxHeightInLines = 4) else TextFieldLineLimits.SingleLine,
                            textStyle = style,
                            cursorBrush = cursor,
                            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = if (multiline) ImeAction.Default else ImeAction.Done),
                            onKeyboardAction = if (multiline) null else KeyboardActionHandler { finishEditing() },
                        )
                    }
                } else {
                    val display = if (password) stringResource(R.string.wear_password_mask).repeat(value.length) else value
                    AutoMarqueeText(display.ifEmpty { placeholder }, maxLines = 2, color = color)
                }
                if (errorHint != null) Text(errorHint, color = color, style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
