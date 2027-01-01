package org.bakasu.bakasu.ui.component

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.ActionsSourceMode
import org.bakasu.bakasu.domain.model.actionsEvents
import org.bakasu.bakasu.ui.viewmodel.ActionsBuildViewModel
import org.bakasu.bakasu.ui.viewmodel.ActionsSourceViewModel
import org.bakasu.bakasu.ui.viewmodel.GitHubLoginViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
private fun ActionsChoices(label: String, choices: List<String>, enabled: Boolean, onChoose: (String) -> Unit) {
    if (choices.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(enabled = enabled, onClick = { expanded = true }) { Text(stringResource(R.string.actions_select, label)) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.distinct().forEach { choice ->
                DropdownMenuItem(text = { Text(choice) }, enabled = enabled, onClick = {
                    expanded = false
                    onChoose(choice)
                })
            }
        }
    }
}

@Composable
fun ActionsSourceDialog(moduleId: String, updateJson: String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val viewModel = koinViewModel<ActionsSourceViewModel>(key = "actions-source-$moduleId", parameters = { parametersOf(moduleId, updateJson) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val source = state.source
    val busy = state.busy
    val loaded = state.loaded
    // Keyed apart from the Settings page's login, which would otherwise open a second dialog.
    val login = koinViewModel<GitHubLoginViewModel>(key = "actions-source-login")
    val loginState by login.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.load() }
    fun close() {
        viewModel.reset()
        onDismiss()
    }
    LaunchedEffect(state.saved) {
        if (!state.saved) return@LaunchedEffect
        onSaved()
        close()
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(R.string.actions_source_title)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                if (!loaded) {
                    Text(stringResource(R.string.actions_working))
                } else {
                    ActionsSourceMode.entries.forEach { mode ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = source.mode == mode.value, onClick = { viewModel.setMode(mode.value) })
                            Text(stringResource(mode.label))
                        }
                    }
                }
                if (loaded && source.mode == "actions") {
                    Text(stringResource(R.string.actions_trust))
                    FilledTonalButton(onClick = login::open) {
                        Icon(Icons.TwoTone.Security, contentDescription = null, modifier = Modifier.padding(end = 12.dp))
                        Column {
                            Text(stringResource(R.string.actions_token_title))
                            Text(stringResource(R.string.actions_token_optional), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(source.repo, {
                        viewModel.edit(source.copy(repo = it.trim()))
                    }, label = { Text(stringResource(R.string.actions_repo)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(source.workflow, {
                        viewModel.edit(source.copy(workflow = it.trim()))
                    }, label = { Text(stringResource(R.string.actions_workflow)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ActionsChoices(stringResource(R.string.actions_workflow_short), state.workflows, enabled = !busy) {
                        viewModel.edit(source.copy(workflow = it))
                        if (source.ref.isNotBlank()) viewModel.discover()
                    }
                    OutlinedTextField(source.ref, {
                        viewModel.edit(source.copy(ref = it.trim()))
                    }, label = { Text(stringResource(R.string.actions_branch)) }, placeholder = { Text(stringResource(R.string.actions_branch_example)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ActionsChoices(stringResource(R.string.actions_branch), state.refs, enabled = !busy) {
                        viewModel.edit(source.copy(ref = it))
                        if (source.workflow.isNotBlank()) viewModel.discover()
                    }
                    OutlinedTextField(source.artifact, { viewModel.edit(source.copy(artifact = it)) }, label = { Text(stringResource(R.string.actions_artifact)) }, supportingText = nameWarning(state.artifactMayChange), singleLine = true, modifier = Modifier.fillMaxWidth())
                    ActionsChoices(stringResource(R.string.actions_artifact_short), state.artifacts, enabled = !busy) { viewModel.edit(source.copy(artifact = it)) }
                    OutlinedTextField(source.inner, { viewModel.edit(source.copy(inner = it)) }, label = { Text(stringResource(R.string.actions_inner)) }, supportingText = nameWarning(state.innerMayChange), singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = !busy, onClick = viewModel::discover) { Text(stringResource(if (busy) R.string.actions_working else R.string.actions_discover)) }
                    Text(stringResource(R.string.actions_events))
                    actionsEvents.forEach { event ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = event in source.events, onCheckedChange = { checked -> viewModel.edit(source.copy(events = if (checked) source.events + event else source.events - event)) })
                            Text(event)
                        }
                    }
                    var other by remember(moduleId) { mutableStateOf(state.otherEvents) }
                    OutlinedTextField(other, { value ->
                        other = value
                        viewModel.setOtherEvents(value)
                    }, label = { Text(stringResource(R.string.actions_other_events)) }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(source.fallback, onCheckedChange = { viewModel.edit(source.copy(fallback = it)) })
                        Text(stringResource(R.string.actions_fallback))
                    }
                }
                state.message?.let { Text(it.resolve(LocalResources.current)) }
            }
        },
        confirmButton = {
            TextButton(enabled = loaded && !busy, onClick = viewModel::save) { Text(stringResource(R.string.actions_save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = ::close) { Text(stringResource(R.string.actions_cancel)) } },
    )
    if (loginState.open) ActionsTokenDialog(login)
}

private fun nameWarning(visible: Boolean): (@Composable () -> Unit)? = if (!visible) {
    null
} else {
    { Text(stringResource(R.string.actions_name_warning), color = MaterialTheme.colorScheme.error) }
}

@Composable
fun ActionsTokenDialog(viewModel: GitHubLoginViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    var token by remember { mutableStateOf("") }
    var linkMessage by remember(state.prompt) { mutableStateOf("") }
    val busy = state.busy
    LaunchedEffect(state.completed) { if (state.completed) viewModel.close() }

    AlertDialog(
        onDismissRequest = { if (!busy || state.signingIn) viewModel.close() },
        title = { Text(stringResource(R.string.actions_token_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.actions_token_description))
                Text(
                    stringResource(
                        when {
                            state.signedIn -> R.string.actions_token_signed_in
                            state.configured -> R.string.actions_token_configured
                            else -> R.string.actions_token_absent
                        },
                    ),
                )
                if (viewModel.hasDeviceSignIn) {
                    val prompt = state.prompt
                    if (prompt == null) {
                        TextButton(enabled = !busy, onClick = viewModel::startSignIn) {
                            Text(stringResource(R.string.actions_token_sign_in))
                        }
                    } else {
                        Text(stringResource(R.string.actions_token_sign_in_code, prompt.userCode))
                        TextButton(
                            onClick = {
                                val copied = runCatching {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText(resources.getString(R.string.actions_device_code), prompt.userCode))
                                    clipboard != null
                                }.getOrDefault(false)
                                val opened = runCatching { uriHandler.openUri(prompt.verificationUri) }.isSuccess
                                linkMessage = when {
                                    !opened -> resources.getString(R.string.actions_token_sign_in_open_failed, prompt.verificationUri, prompt.userCode)
                                    copied -> resources.getString(R.string.actions_token_sign_in_copied)
                                    else -> ""
                                }
                            },
                        ) {
                            Text(stringResource(R.string.actions_token_sign_in_open))
                        }
                        Text(stringResource(R.string.actions_token_sign_in_waiting))
                    }
                    Text(stringResource(R.string.actions_token_or_pat))
                }
                OutlinedTextField(
                    token,
                    { token = it },
                    enabled = !busy,
                    label = { Text(stringResource(R.string.actions_token_input)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.configured) {
                    TextButton(enabled = !busy, onClick = { viewModel.setToken("") }) {
                        Text(stringResource(R.string.actions_token_remove))
                    }
                }
                state.message?.let { Text(it.resolve(resources)) }
                if (linkMessage.isNotBlank()) Text(linkMessage)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && token.isNotBlank(), onClick = { viewModel.setToken(token) }) {
                Text(stringResource(R.string.actions_save))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy || state.signingIn,
                onClick = viewModel::close,
            ) {
                Text(stringResource(R.string.actions_cancel))
            }
        },
    )
}

@Composable
fun ActionsBuildDialog(
    moduleId: String,
    source: ActionsSource,
    onDismiss: () -> Unit,
    onSelected: (ActionsUpdates.BuildSelection) -> Unit,
) {
    val viewModel = koinViewModel<ActionsBuildViewModel>(key = "actions-build-$moduleId")
    val state by viewModel.state.collectAsStateWithLifecycle()
    var input by remember(moduleId, source) { mutableStateOf("") }
    LaunchedEffect(moduleId, source) { viewModel.load(moduleId, source) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.actions_select_build)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.actions_recent_runs))
                val message = state.message
                if (state.loading) {
                    Text(stringResource(R.string.actions_working))
                } else if (message != null) {
                    Text(message.resolve(LocalResources.current))
                } else if (state.runs.isEmpty()) {
                    Text(stringResource(R.string.actions_no_recent_runs))
                }
                state.runs.forEach { run ->
                    TextButton(onClick = { onSelected(ActionsUpdates.BuildSelection(source, recent = run)) }) {
                        Text(stringResource(R.string.actions_recent_run, run.number, run.attempt, run.title))
                    }
                }
                OutlinedTextField(
                    input,
                    { input = it },
                    label = { Text(stringResource(R.string.actions_run_input)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = input.isNotBlank(), onClick = {
                onSelected(ActionsUpdates.BuildSelection(source, input = input))
            }) { Text(stringResource(R.string.actions_select_build)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.actions_cancel)) } },
    )
}
