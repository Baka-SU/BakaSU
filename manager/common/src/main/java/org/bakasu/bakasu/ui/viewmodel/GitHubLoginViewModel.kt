package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.module.actions.DeviceCodePrompt
import org.bakasu.bakasu.domain.model.ActionsMessage
import org.bakasu.bakasu.domain.model.actionsMessage
import org.bakasu.bakasu.domain.usecase.ManageGitHubLoginUseCase

data class GitHubLoginUiState(
    val open: Boolean = false,
    val configured: Boolean = false,
    val signedIn: Boolean = false,
    val busy: Boolean = true,
    val signingIn: Boolean = false,
    val prompt: DeviceCodePrompt? = null,
    val message: ActionsMessage? = null,
    val completed: Boolean = false,
)

// Owns the approval polling so it outlives the screen that shows the code.
class GitHubLoginViewModel(private val login: ManageGitHubLoginUseCase) : ViewModel() {
    val hasDeviceSignIn = login.hasDeviceSignIn()
    private val mutableState = MutableStateFlow(GitHubLoginUiState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    // The phone's main screen is rebuilt on rotation, so it cannot remember that the login was open.
    fun open() {
        if (job != null) return
        mutableState.update { it.copy(open = true) }
        job = viewModelScope.launch {
            val loaded = try {
                val configured = login.hasToken()
                GitHubLoginUiState(open = true, configured = configured, signedIn = configured && login.isDeviceAuth(), busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep removal available for a credential that can no longer be decrypted.
                GitHubLoginUiState(open = true, configured = true, busy = false, message = ActionsMessage(R.string.actions_token_read_error))
            }
            mutableState.value = loaded
        }
    }

    fun startSignIn() = change(signingIn = true, failure = { it.actionsMessage(R.string.actions_token_sign_in_error) }) {
        val prompt = login.startDeviceSignIn()
        mutableState.update { it.copy(prompt = prompt) }
        login.completeDeviceSignIn(prompt)
    }

    fun setToken(value: String) = change(signingIn = false, failure = { ActionsMessage(R.string.actions_token_save_error) }) {
        login.setToken(value)
    }

    fun close() {
        job?.cancel()
        job = null
        mutableState.value = GitHubLoginUiState()
    }

    // Whoever cancels a job also replaces the state, so a cancelled job must not touch it.
    private fun change(signingIn: Boolean, failure: (Exception) -> ActionsMessage, block: suspend () -> Unit) {
        job?.cancel()
        mutableState.update { it.copy(busy = true, signingIn = signingIn, prompt = null, message = null) }
        job = viewModelScope.launch {
            try {
                block()
                mutableState.update { it.copy(busy = false, signingIn = false, prompt = null, completed = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(busy = false, signingIn = false, prompt = null, message = failure(e)) }
            }
        }
    }
}
