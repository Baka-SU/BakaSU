package org.bakasu.bakasu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.bakasu.bakasu.data.network.LinkException
import org.bakasu.bakasu.data.network.LinkFailure
import org.bakasu.bakasu.data.network.LinkRepository
import org.bakasu.bakasu.data.network.LinkResolution
import org.bakasu.bakasu.data.network.LinkTarget
import org.bakasu.bakasu.domain.GetPreferencesUseCase
import org.bakasu.bakasu.domain.model.BridgeException
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.usecase.ConfigureCompanionBridgeUseCase
import org.bakasu.bakasu.domain.usecase.ObserveCompanionBridgeUseCase

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

sealed interface LinkEvent {
    data class WebView(val url: String) : LinkEvent
    data class WebUi(val moduleId: String) : LinkEvent
}

data class LinkResult(val reason: LinkFailure?, val bridgeFailure: BridgeFailure? = null, val automaticLink: Boolean = false, val onWatch: Boolean = false)

class LinkViewModel(
    private val repository: LinkRepository,
    private val getPreferences: GetPreferencesUseCase,
    observeBridge: ObserveCompanionBridgeUseCase,
    private val configureBridge: ConfigureCompanionBridgeUseCase,
) : ViewModel() {
    private val mutableEvents = MutableSharedFlow<LinkEvent>()
    val events = mutableEvents.asSharedFlow()
    private val mutableLoading = MutableStateFlow(false)
    val loading = mutableLoading.asStateFlow()
    private val mutableResult = MutableStateFlow<LinkResult?>(null)
    val result = mutableResult.asStateFlow()
    private var task: Job? = null
    private data class WebViewRequest(val url: String, val mode: String, val resolution: LinkResolution)
    private var webViewRequest: WebViewRequest? = null
    private var navigatingLink = false
    val transfer = observeBridge.transfer
    val permissionRequest = observeBridge.permissionRequest
    fun answerPermission(id: String, granted: Boolean) = configureBridge.answerPermission(id, granted)
    fun answerComparison(id: String, approved: Boolean) = configureBridge.answerComparison(id, approved)
    fun dismissTransfer() = configureBridge.dismissTransfer()

    private val mode get() = getPreferences().link

    fun open(url: String) = open(url, mode)

    fun navigateWithinLink(navigate: () -> Unit) {
        navigatingLink = true
        try {
            navigate()
        } finally {
            navigatingLink = false
        }
    }

    fun onNavigation() {
        if (!navigatingLink) cancel()
    }

    fun webViewFailed(url: String) {
        val request = webViewRequest?.takeIf { it.url == url } ?: return
        if (task?.isActive == true) {
            task?.invokeOnCompletion { error ->
                if (error == null) viewModelScope.launch { webViewFailed(url) }
            }
            return
        }
        webViewRequest = null
        run(automaticLink = request.mode == "auto", onWatch = request.mode == "webview") {
            showResolution(url, request.mode, repository.continueLink(url, request.resolution.remaining, request.resolution.phoneFailure))
        }
    }

    fun webViewOpened(url: String) {
        if (webViewRequest?.url == url) webViewRequest = null
    }

    private fun open(url: String, mode: String) = run(automaticLink = mode == "auto", onWatch = mode == "webview") {
        webViewRequest = null
        showResolution(url, mode, repository.resolve(url, mode))
    }

    private suspend fun showResolution(url: String, mode: String, resolution: LinkResolution) {
        when (resolution.target) {
            LinkTarget.WEBVIEW -> {
                webViewRequest = WebViewRequest(url, mode, resolution)
                mutableEvents.emit(LinkEvent.WebView(url))
            }

            LinkTarget.BROWSER -> Unit

            LinkTarget.PHONE -> Unit
        }
    }

    fun openWebUi(moduleId: String, moduleName: String) {
        val mode = mode
        run(automaticLink = mode == "auto", onWatch = mode == "webview") {
            webViewRequest = null
            val resolution = repository.resolveWebUi(moduleId, moduleName, mode)
            if (resolution.target == LinkTarget.WEBVIEW) {
                mutableEvents.emit(LinkEvent.WebUi(moduleId))
            }
        }
    }

    fun fail() {
        mutableResult.value = LinkResult(null, onWatch = true)
    }

    fun dismissResult() {
        mutableResult.value = null
    }

    fun cancel() {
        webViewRequest = null
        task?.cancel()
        configureBridge.cancelTransfer()
    }

    private fun run(automaticLink: Boolean = false, onWatch: Boolean = false, block: suspend () -> Unit) {
        if (task?.isActive == true) return
        task = viewModelScope.launch {
            mutableLoading.value = true
            mutableResult.value = null
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: BridgeException) {
                if (automaticLink) {
                    mutableResult.value = LinkResult(null, bridgeFailure = error.reason, automaticLink = true)
                }
            } catch (error: Exception) {
                val linkError = error as? LinkException
                mutableResult.value = LinkResult(linkError?.reason, linkError?.phoneFailure, automaticLink, onWatch)
            } finally {
                mutableLoading.value = false
            }
        }
    }
}
