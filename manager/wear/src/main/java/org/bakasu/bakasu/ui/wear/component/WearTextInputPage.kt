package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun WearTextInputPage(title: String, initialValue: String, multiline: Boolean = false, autoFocus: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text, placeholder: String? = null, canSubmit: (String) -> Boolean = { true }, onSubmit: (String) -> Unit) {
    var value by rememberSaveable(title, initialValue) { mutableStateOf(initialValue) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = { if (canSubmit(value)) onSubmit(value) }
    WearList(onConfirm = submit, confirmEnabled = canSubmit(value)) { spec ->
        item { WearPageHeader(spec, title) }
        item {
            WearScaledItem(spec) {
                val textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = if (multiline) MaterialTheme.typography.bodyLarge.textAlign else TextAlign.Center,
                )
                BasicTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = !multiline,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = keyboardType),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(focus)
                        .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
                        .padding(12.dp).semantics { contentDescription = title },
                    decorationBox = { field ->
                        if (multiline) {
                            if (value.isEmpty()) Text(placeholder ?: title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            field()
                            return@BasicTextField
                        }
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (value.isEmpty()) {
                                Text(
                                    placeholder ?: title,
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = textStyle,
                                    textAlign = textStyle.textAlign,
                                )
                            }
                            Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { field() }
                        }
                    },
                )
                LaunchedEffect(autoFocus) {
                    if (autoFocus) {
                        focus.requestFocus()
                        keyboard?.show()
                    }
                }
            }
        }
    }
}
