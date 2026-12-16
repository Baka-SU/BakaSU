package org.bakasu.bakasu.ui.wear.screen.susfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class SuSFSUidSession {
    var active = true

    fun close(onBack: () -> Unit) {
        if (active) onBack()
    }
}

suspend fun submitSuSFS(
    execute: suspend () -> Boolean,
    refresh: suspend () -> Unit,
    onResult: (Boolean) -> Unit,
    onSuccess: () -> Unit,
) {
    val completed = execute()
    currentCoroutineContext().ensureActive()
    if (completed) refresh()
    currentCoroutineContext().ensureActive()
    onResult(completed)
    if (completed) onSuccess()
}
