package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.domain.model.ActionsMessage
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.actionsEvents
import org.bakasu.bakasu.domain.model.actionsMessage
import org.bakasu.bakasu.domain.model.unsupportedActionsEvents
import org.bakasu.bakasu.domain.usecase.ConfigureActionsSourceUseCase

data class ActionsSourceUiState(
    val source: ActionsSource = ActionsSource(),
    val discoveredFor: ActionsSource? = null,
    val discovery: ActionsUpdates.Discovery? = null,
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val message: ActionsMessage? = null,
    val saved: Boolean = false,
) {
    private val repositoryDiscovery = discovery?.takeIf { discoveredFor?.repo.equals(source.repo, ignoreCase = true) }
    val workflows = repositoryDiscovery?.workflows.orEmpty()
    val refs = repositoryDiscovery?.refs.orEmpty()

    val otherEvents = (source.events - actionsEvents - unsupportedActionsEvents).sorted().joinToString(", ")

    val artifactMayChange = mayChange(source.artifact)
    val innerMayChange = mayChange(source.inner)

    // Artifact names come from one run, so they only apply to the filters that found it.
    val artifacts = repositoryDiscovery?.takeIf {
        discoveredFor?.workflow == source.workflow && discoveredFor.ref == source.ref && discoveredFor.events == source.events
    }?.artifacts.orEmpty()
}

class ActionsSourceViewModel(
    private val moduleId: String,
    private val updateJson: String,
    private val configure: ConfigureActionsSourceUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ActionsSourceUiState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    fun load() {
        if (mutableState.value.loaded || job?.isActive == true) return
        job = viewModelScope.launch {
            val loaded = try {
                ActionsSourceUiState(source = configure.source(moduleId), loaded = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep the unreadable preference unchanged until the user explicitly saves a replacement.
                ActionsSourceUiState(loaded = true, message = ActionsMessage(R.string.actions_source_recovery))
            }
            mutableState.value = loaded
        }
    }

    fun setMode(mode: String) {
        val source = mutableState.value.source
        val repo = if (mode == "actions" && source.repo.isBlank()) suggestedRepo(updateJson) else source.repo
        edit(source.copy(mode = mode, repo = repo))
    }

    fun edit(source: ActionsSource) = mutableState.update {
        if (it.source.repo == source.repo) it.copy(source = source) else it.copy(source = source, discoveredFor = null, discovery = null)
    }

    fun setOtherEvents(value: String) {
        val source = mutableState.value.source
        val others = value.split(',').map { it.trim() }.filter { it.isNotBlank() && it !in actionsEvents && it !in unsupportedActionsEvents }
        edit(source.copy(events = (source.events intersect actionsEvents.toSet()) + others))
    }

    fun clearMessage() = mutableState.update { it.copy(message = null) }

    fun discover() = perform { source ->
        val result = runCatching { configure.discover(source) }.onFailure { if (it is CancellationException) throw it }
        mutableState.update { current ->
            // The user may have replaced the repository while this request was running.
            if (!current.source.repo.equals(source.repo, ignoreCase = true)) return@update current
            result.fold(
                onSuccess = { current.copy(discoveredFor = source, discovery = it) },
                onFailure = { current.copy(message = it.actionsMessage(R.string.actions_discovery_error)) },
            )
        }
    }

    fun save() = perform { source ->
        val result = runCatching { configure.saveSource(moduleId, source) }.onFailure { if (it is CancellationException) throw it }
        mutableState.update { it.copy(saved = result.isSuccess, message = result.exceptionOrNull()?.actionsMessage(R.string.actions_config_error)) }
    }

    fun reset() {
        job?.cancel()
        job = null
        mutableState.value = ActionsSourceUiState()
    }

    private fun perform(block: suspend (ActionsSource) -> Unit) {
        val current = mutableState.value
        if (!current.loaded || current.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        job = viewModelScope.launch {
            block(current.source)
            mutableState.update { it.copy(busy = false) }
        }
    }
}

// Version and run numbers differ between builds, so an exact name containing one may only match a single build.
private fun mayChange(name: String) = name.any { it.isDigit() } && name.none { it == '*' || it == '?' }

private fun suggestedRepo(updateJson: String): String {
    val url = updateJson.toHttpUrlOrNull() ?: return ""
    if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() || url.host !in setOf("github.com", "raw.githubusercontent.com")) return ""
    val parts = url.pathSegments.take(2)
    if (parts.size != 2 || parts.any { !it.matches(Regex("[A-Za-z0-9_.-]+")) || it == "." || it == ".." }) return ""
    return parts.joinToString("/")
}
