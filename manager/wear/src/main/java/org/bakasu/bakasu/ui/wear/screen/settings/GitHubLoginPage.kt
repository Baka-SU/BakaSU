package org.bakasu.bakasu.ui.wear.screen.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.GitHubLoginViewModel
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.DescriptionText
import org.bakasu.bakasu.ui.wear.component.InfoCard
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun GitHubLoginPage(onBack: () -> Unit, onOpenLink: (String) -> Unit) {
    val viewModel = koinViewModel<GitHubLoginViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val codeLabel = stringResource(R.string.actions_device_code)
    var token by remember { mutableStateOf("") }
    fun reload() {
        token = ""
        viewModel.close()
        viewModel.open()
    }
    LaunchedEffect(viewModel) { viewModel.open() }
    LaunchedEffect(state.completed) { if (state.completed) reload() }
    val prompt = state.prompt
    if (prompt != null) {
        // The code has to stay readable while it is typed into another device.
        val view = LocalView.current
        DisposableEffect(view) {
            val previous = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
    }
    ScreenList(
        pageTitle = stringResource(R.string.actions_token_title),
        onBack = onBack,
        isRefreshing = state.busy && prompt == null,
        onConfirm = if (token.isBlank()) null else ({ viewModel.setToken(token) }),
        confirmLabel = stringResource(R.string.actions_save),
        confirmEnabled = !state.busy,
    ) { spec ->
        state.message?.let { message -> item { DescriptionText(spec, message.resolve(LocalResources.current)) } }
        if (prompt != null) {
            item { DescriptionText(spec, stringResource(AppR.string.wear_github_enter_code, prompt.verificationUri.removePrefix("https://"))) }
            item {
                InfoCard(spec) {
                    Text(prompt.userCode, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                }
            }
            item { DescriptionText(spec, stringResource(R.string.actions_token_sign_in_waiting)) }
            item {
                ActionButton(spec, Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.actions_token_sign_in_open), {
                    clipboard?.setPrimaryClip(ClipData.newPlainText(codeLabel, prompt.userCode))
                    onOpenLink(prompt.verificationUri)
                })
            }
            item { ActionButton(spec, Icons.Rounded.Close, stringResource(R.string.actions_cancel), ::reload, colors = ButtonDefaults.filledTonalButtonColors()) }
            return@ScreenList
        }
        item {
            DescriptionText(
                spec,
                stringResource(
                    when {
                        state.signedIn -> R.string.actions_token_signed_in
                        state.configured -> R.string.actions_token_configured
                        else -> R.string.actions_token_absent
                    },
                ),
            )
        }
        if (viewModel.hasDeviceSignIn) {
            item { ActionButton(spec, Icons.Rounded.Person, stringResource(R.string.actions_token_sign_in), viewModel::startSignIn, enabled = !state.busy) }
        }
        item {
            SettingsTextFieldWidget(
                spec,
                stringResource(R.string.actions_token_input),
                token,
                { token = it },
                icon = Icons.Rounded.Key,
                enabled = !state.busy,
                keyboardType = KeyboardType.Password,
            )
        }
        if (state.configured) {
            item {
                ActionButton(
                    spec,
                    Icons.Rounded.Delete,
                    stringResource(R.string.actions_token_remove),
                    { viewModel.setToken("") },
                    enabled = !state.busy,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
    }
}
