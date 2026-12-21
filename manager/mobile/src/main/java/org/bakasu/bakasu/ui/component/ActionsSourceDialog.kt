package org.bakasu.bakasu.ui.component

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.data.module.actions.DeviceCodePrompt
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.actionsEvents
import org.bakasu.bakasu.domain.model.actionsMessage
import org.bakasu.bakasu.domain.model.unsupportedActionsEvents
import org.bakasu.bakasu.domain.usecase.ConfigureActionsSourceUseCase
import org.bakasu.bakasu.domain.usecase.ManageGitHubLoginUseCase
import org.bakasu.bakasu.domain.usecase.PrepareActionsBuildUseCase
import org.koin.compose.koinInject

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

private fun suggestedRepo(updateJson: String): String {
    val url = updateJson.toHttpUrlOrNull() ?: return ""
    if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() || url.host !in setOf("github.com", "raw.githubusercontent.com")) return ""
    val parts = url.pathSegments.take(2)
    if (parts.size != 2 || parts.any { !it.matches(Regex("[A-Za-z0-9_.-]+")) || it == "." || it == ".." }) return ""
    return parts.joinToString("/")
}

@Composable
fun ActionsSourceDialog(moduleId: String, updateJson: String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val updates = koinInject<ConfigureActionsSourceUseCase>()
    val resources = LocalResources.current
    var source by remember(moduleId) { mutableStateOf(ActionsSource()) }
    var loaded by remember(moduleId) { mutableStateOf(false) }
    var discovery by remember(moduleId) { mutableStateOf<Pair<ActionsSource, ActionsUpdates.Discovery>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val knownEvents = actionsEvents.toSet() + unsupportedActionsEvents
    val repositoryDiscovery = discovery?.takeIf { it.first.repo.equals(source.repo, ignoreCase = true) }
    val artifactChoices = repositoryDiscovery?.takeIf {
        it.first.workflow == source.workflow && it.first.ref == source.ref && it.first.events == source.events
    }?.second?.artifacts.orEmpty()
    fun discover() {
        if (busy) return
        val snapshot = source
        busy = true
        message = ""
        scope.launch {
            try {
                val result = updates.discover(snapshot)
                if (source.repo.equals(snapshot.repo, ignoreCase = true)) discovery = snapshot to result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (source.repo.equals(snapshot.repo, ignoreCase = true)) message = e.actionsMessage(R.string.actions_discovery_error).resolve(resources)
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(moduleId) {
        try {
            source = updates.source(moduleId)
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the unreadable preference unchanged until the user explicitly saves a replacement.
            source = ActionsSource()
            message = resources.getString(R.string.actions_source_recovery)
            loaded = true
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.actions_source_title)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                if (!loaded) {
                    Text(stringResource(R.string.actions_working))
                } else {
                    listOf("default" to stringResource(R.string.actions_default), "actions" to stringResource(R.string.actions_mode), "disabled" to stringResource(R.string.actions_disabled)).forEach { (mode, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = source.mode == mode, onClick = { source = source.copy(mode = mode, repo = if (mode == "actions" && source.repo.isBlank()) suggestedRepo(updateJson) else source.repo) })
                            Text(label)
                        }
                    }
                }
                if (loaded && source.mode == "actions") {
                    Text(stringResource(R.string.actions_trust))
                    Text(stringResource(R.string.actions_token_hint))
                    OutlinedTextField(source.repo, {
                        source = source.copy(repo = it.trim())
                        discovery = null
                    }, label = { Text(stringResource(R.string.actions_repo)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(source.workflow, {
                        source = source.copy(workflow = it.trim())
                    }, label = { Text(stringResource(R.string.actions_workflow)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ActionsChoices(stringResource(R.string.actions_workflow_short), repositoryDiscovery?.second?.workflows.orEmpty(), enabled = !busy) {
                        source = source.copy(workflow = it)
                        if (source.ref.isNotBlank()) discover()
                    }
                    OutlinedTextField(source.ref, {
                        source = source.copy(ref = it.trim())
                    }, label = { Text(stringResource(R.string.actions_branch)) }, placeholder = { Text(stringResource(R.string.actions_branch_example)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ActionsChoices(stringResource(R.string.actions_branch), repositoryDiscovery?.second?.refs.orEmpty(), enabled = !busy) {
                        source = source.copy(ref = it)
                        if (source.workflow.isNotBlank()) discover()
                    }
                    OutlinedTextField(source.artifact, { source = source.copy(artifact = it) }, label = { Text(stringResource(R.string.actions_artifact)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ActionsChoices(stringResource(R.string.actions_artifact_short), artifactChoices, enabled = !busy) { source = source.copy(artifact = it) }
                    OutlinedTextField(source.inner, { source = source.copy(inner = it) }, label = { Text(stringResource(R.string.actions_inner)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = !busy, onClick = { discover() }) { Text(stringResource(if (busy) R.string.actions_working else R.string.actions_discover)) }
                    Text(stringResource(R.string.actions_events))
                    actionsEvents.forEach { event ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = event in source.events, onCheckedChange = { checked -> source = source.copy(events = if (checked) source.events + event else source.events - event) })
                            Text(event)
                        }
                    }
                    var other by remember(moduleId) { mutableStateOf((source.events - knownEvents).sorted().joinToString(", ")) }
                    OutlinedTextField(other, { value ->
                        other = value
                        source = source.copy(events = (source.events intersect actionsEvents.toSet()) + value.split(',').map { it.trim() }.filter { it.isNotBlank() && it !in knownEvents })
                    }, label = { Text(stringResource(R.string.actions_other_events)) }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(source.fallback, onCheckedChange = { source = source.copy(fallback = it) })
                        Text(stringResource(R.string.actions_fallback))
                    }
                }
                if (message.isNotBlank()) Text(message)
            }
        },
        confirmButton = {
            TextButton(enabled = loaded && !busy, onClick = {
                val snapshot = source
                busy = true
                scope.launch {
                    try {
                        updates.saveSource(moduleId, snapshot)
                        onSaved()
                        onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = e.actionsMessage(R.string.actions_config_error).resolve(resources)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.actions_save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.actions_cancel)) } },
    )
}

@Composable
fun ActionsTokenDialog(onDismiss: () -> Unit) {
    val updates = koinInject<ManageGitHubLoginUseCase>()
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val hasDeviceSignIn = remember { updates.hasDeviceSignIn() }
    var token by remember { mutableStateOf("") }
    var configured by remember { mutableStateOf(false) }
    var signedInWithGitHub by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var devicePrompt by remember { mutableStateOf<DeviceCodePrompt?>(null) }
    var authJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        try {
            configured = updates.hasToken()
            signedInWithGitHub = configured && updates.isDeviceAuth()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = resources.getString(R.string.actions_token_read_error)
            configured = true
        } finally {
            busy = false
        }
    }

    fun cancelSignIn() {
        authJob?.cancel()
        authJob = null
        devicePrompt = null
    }

    fun startSignIn() {
        cancelSignIn()
        busy = true
        message = ""
        authJob = scope.launch {
            try {
                val prompt = updates.startDeviceSignIn()
                devicePrompt = prompt
                updates.completeDeviceSignIn(prompt)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                devicePrompt = null
                message = e.actionsMessage(R.string.actions_token_sign_in_error).resolve(resources)
            } finally {
                busy = false
                authJob = null
            }
        }
    }

    fun change(value: String) {
        cancelSignIn()
        busy = true
        scope.launch {
            try {
                updates.setToken(value)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = resources.getString(R.string.actions_token_save_error)
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (authJob != null) {
                cancelSignIn()
                onDismiss()
            } else if (!busy) {
                onDismiss()
            }
        },
        title = { Text(stringResource(R.string.actions_token_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.actions_token_description))
                Text(
                    stringResource(
                        when {
                            signedInWithGitHub -> R.string.actions_token_signed_in
                            configured -> R.string.actions_token_configured
                            else -> R.string.actions_token_absent
                        },
                    ),
                )
                if (hasDeviceSignIn) {
                    val prompt = devicePrompt
                    if (prompt == null) {
                        TextButton(enabled = !busy, onClick = { startSignIn() }) {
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
                                message = when {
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
                if (configured) {
                    TextButton(enabled = !busy, onClick = { change("") }) {
                        Text(stringResource(R.string.actions_token_remove))
                    }
                }
                if (message.isNotBlank()) Text(message)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && token.isNotBlank(), onClick = { change(token) }) {
                Text(stringResource(R.string.actions_save))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy || authJob != null,
                onClick = {
                    cancelSignIn()
                    onDismiss()
                },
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
    val updates = koinInject<PrepareActionsBuildUseCase>()
    val resources = LocalResources.current
    var runs by remember(moduleId, source) { mutableStateOf<List<ActionsUpdates.RecentRun>>(emptyList()) }
    var loading by remember(moduleId, source) { mutableStateOf(true) }
    var message by remember(moduleId, source) { mutableStateOf("") }
    var input by remember(moduleId, source) { mutableStateOf("") }
    LaunchedEffect(moduleId, source) {
        try {
            runs = updates.recentRuns(moduleId, source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.actionsMessage(R.string.actions_runs_error).resolve(resources)
        } finally {
            loading = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.actions_select_build)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.actions_recent_runs))
                if (loading) {
                    Text(stringResource(R.string.actions_working))
                } else if (message.isNotBlank()) {
                    Text(message)
                } else if (runs.isEmpty()) {
                    Text(stringResource(R.string.actions_no_recent_runs))
                }
                runs.forEach { run ->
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
