package org.bakasu.bakasu.ui.wear.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ProxyConfig
import org.bakasu.bakasu.domain.model.ProxyType
import org.bakasu.bakasu.ui.util.ProxyForm
import org.bakasu.bakasu.ui.wear.component.settings.ChoicePage
import org.bakasu.bakasu.ui.wear.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget

@Composable
fun ProxyPage(initial: ProxyConfig, onBack: () -> Unit, onSave: (ProxyConfig) -> Unit) {
    var type by rememberSaveable { mutableStateOf(initial.type) }
    var host by rememberSaveable { mutableStateOf(initial.host) }
    var port by rememberSaveable { mutableStateOf(initial.port.takeIf { it > 0 }?.toString().orEmpty()) }
    var authenticate by rememberSaveable { mutableStateOf(initial.hasCredentials) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val form = ProxyForm(initial, type, host, port, authenticate, username, password)
    ChoicePage(
        title = stringResource(R.string.settings_set_proxy),
        choices = ProxyType.entries.map { it.name to stringResource(it.label) },
        selected = type.name,
        onBack = onBack,
        onConfirm = {
            form.config?.let {
                onSave(it)
                onBack()
            }
        },
        confirmEnabled = form.config != null,
        extraContent = { spec ->
            if (type == ProxyType.SYSTEM) return@ChoicePage
            item {
                SettingsTextFieldWidget(
                    spec,
                    stringResource(R.string.proxy_host),
                    host,
                    { host = it },
                    keyboardType = KeyboardType.Uri,
                    errorHint = form.hostError?.let { stringResource(it) },
                )
            }
            item {
                SettingsTextFieldWidget(
                    spec,
                    stringResource(R.string.proxy_port),
                    port,
                    { port = it },
                    keyboardType = KeyboardType.Number,
                    errorHint = form.portError?.let { stringResource(it) },
                )
            }
            item {
                SettingsSwitchWidget(
                    spec,
                    stringResource(R.string.proxy_authentication),
                    checked = authenticate,
                    onCheckedChange = { authenticate = it },
                    secondaryLabel = form.credentialHint?.let { stringResource(it) },
                )
            }
            if (!form.showCredentials) return@ChoicePage
            item {
                SettingsTextFieldWidget(
                    spec,
                    stringResource(R.string.proxy_username),
                    username,
                    { username = it },
                    errorHint = form.usernameError?.let { stringResource(it) },
                )
            }
            item {
                SettingsTextFieldWidget(
                    spec,
                    stringResource(R.string.proxy_password),
                    password,
                    { password = it },
                    keyboardType = KeyboardType.Password,
                    errorHint = form.passwordError?.let { stringResource(it) },
                )
            }
        },
        onChoose = { type = ProxyType.valueOf(it) },
    )
}
