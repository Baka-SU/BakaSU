package org.bakasu.bakasu.data.companion

import java.net.URI
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.bakasu.bakasu.domain.model.BridgeAction
import org.bakasu.bakasu.domain.model.BridgeException
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.domain.model.BridgeRequest

internal val CONFIRMATION_TIMEOUT = 3.minutes

internal class PendingBridgeRequest(val request: BridgeRequest) {
    val approval = CompletableDeferred<Boolean>()
    val rejection = CompletableDeferred<Unit>()
    val opened = CompletableDeferred<Boolean>()
    val presented = CompletableDeferred<Unit>()
    var expired = false
        private set

    @Synchronized
    fun expire() {
        expired = true
        opened.complete(false)
    }
}

internal fun exchangeHandoff(sendReady: () -> Unit, readResult: () -> BridgeMessage) = try {
    sendReady()
    when (val result = readResult()) {
        BridgeMessage.Opened -> Unit

        is BridgeMessage.Error -> when (result.reason) {
            BridgeFailure.OPEN_FAILED, BridgeFailure.REJECTED -> throw BridgeException(result.reason)
            else -> throw BridgeException(BridgeFailure.RESULT_UNKNOWN)
        }

        else -> throw BridgeException(BridgeFailure.RESULT_UNKNOWN)
    }
} catch (error: Exception) {
    if (error is CancellationException || error is BridgeException) throw error
    throw BridgeException(BridgeFailure.RESULT_UNKNOWN, error)
}

fun isValidHandoff(action: BridgeAction, value: String): Boolean = when (action) {
    BridgeAction.LINK -> runCatching { URI(value).let { it.scheme in setOf("http", "https") && !it.host.isNullOrBlank() } }.getOrDefault(false)
    BridgeAction.WEBUI -> value.isNotBlank() && '/' !in value && '\\' !in value && value != "." && value != ".."
}

internal fun handoffAuthenticationAction(action: BridgeAction, value: String, title: String): String = "handoff:${action.name}:${value.length}:$value:$title"
