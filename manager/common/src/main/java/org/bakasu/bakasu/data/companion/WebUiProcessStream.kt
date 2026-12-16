package org.bakasu.bakasu.data.companion

import java.io.IOException
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.BufferedSource
import org.bakasu.bakasu.domain.model.WebUiCommandResult
import org.bakasu.bakasu.domain.model.WebUiProcess

internal class RemoteWebUiProcess(
    private val execute: (onConnection: (BridgeConnection) -> Unit, read: (BufferedSource) -> WebUiCommandResult) -> WebUiCommandResult,
) : WebUiProcess {
    private var connection: BridgeConnection? = null
    private var closed = false

    override fun start(
        onStdout: (String) -> Unit,
        onStderr: (String) -> Unit,
        onComplete: (WebUiCommandResult) -> Unit,
    ) {
        val attach = fun(socket: BridgeConnection) = synchronized(this) {
            check(!closed)
            connection = socket
        }
        thread(name = "remote-webui-spawn") {
            val result = runCatching { execute(attach) { it.readProcessResult(onStdout, onStderr) } }
            synchronized(this) { connection = null }
            onComplete(result.getOrElse { WebUiCommandResult(-1, "", it.message.orEmpty()) })
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        connection?.close()
    }
}

private fun BufferedSource.readProcessResult(onStdout: (String) -> Unit, onStderr: (String) -> Unit): WebUiCommandResult {
    while (true) {
        when (val event = readMessage()) {
            is BridgeMessage.Stdout -> onStdout(event.text)
            is BridgeMessage.Stderr -> onStderr(event.text)
            is BridgeMessage.Exit -> return event.result
            else -> return WebUiCommandResult(-1, "", "")
        }
    }
}

internal suspend fun serveWebUiProcess(connection: BridgeConnection, spawn: () -> WebUiProcess) = coroutineScope {
    val streaming = async {
        streamWebUiProcess(spawn()) { event ->
            CompanionBridgeRepository.handshake(connection.socket) { connection.output.writeMessage(event) }
        }
    }
    val disconnected = launch(Dispatchers.IO) {
        try {
            connection.input.exhausted()
        } catch (_: IOException) {
        } finally {
            streaming.cancel()
        }
    }
    try {
        streaming.await()
    } finally {
        connection.close()
        disconnected.cancel()
    }
}

private suspend fun streamWebUiProcess(process: WebUiProcess, write: (BridgeMessage) -> Unit) = withContext(Dispatchers.IO) {
    val events = Channel<BridgeMessage>(Channel.UNLIMITED)
    try {
        process.start(
            onStdout = { events.trySend(BridgeMessage.Stdout(it)) },
            onStderr = { events.trySend(BridgeMessage.Stderr(it)) },
            onComplete = { events.trySend(BridgeMessage.Exit(it)) },
        )
        for (event in events) {
            write(event)
            if (event is BridgeMessage.Exit) break
        }
    } finally {
        events.cancel()
        process.close()
    }
}
