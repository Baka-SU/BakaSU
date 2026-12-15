package org.bakasu.bakasu.data.module.actions

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Test

class ActionsTransportTest {
    @Test
    fun readsAndClosesResponse() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("payload").setHeader("ETag", "test"))
            val client = OkHttpClient()
            val result = client.executeCancellable(Request.Builder().url(server.url("/test")).build()) {
                Triple(it.code, it.header("ETag"), it.body!!.string())
            }
            check(result == Triple(200, "test", "payload"))
            check(server.takeRequest(2, TimeUnit.SECONDS)?.path == "/test")
        }
    }

    @Test
    fun preparationFailureDoesNotCancelLoadingScope() = runBlocking {
        val parent = Job()
        val scope = CoroutineScope(coroutineContext + parent)
        val failure = IllegalStateException("Preparation failed")
        try {
            val result = scope.async {
                actionsPreparationResult<Unit> { throw failure }
            }.await()
            check(result.exceptionOrNull() === failure)
            check(parent.isActive)
            check(scope.async { actionsPreparationResult { 42 } }.await().getOrThrow() == 42)
            val canceled = scope.async {
                actionsPreparationResult<Unit> { throw CancellationException("Canceled") }
            }
            check(runCatching { canceled.await() }.exceptionOrNull() is CancellationException)
            check(parent.isActive)
        } finally {
            parent.cancel()
        }
    }

    @Test
    fun readerFailureCompletesContinuation() = runBlocking {
        MockWebServer().use { server ->
            val client = OkHttpClient()
            val request = Request.Builder().url(server.url("/failure")).build()
            for (failure in listOf(IllegalStateException("Reader failed"), AssertionError("Reader error"))) {
                server.enqueue(MockResponse().setBody("payload"))
                val result = runCatching {
                    withTimeout(5_000) {
                        client.executeCancellable<Unit>(request) { throw failure }
                    }
                }
                // Coroutine stack-trace recovery can copy exceptions across suspension points.
                val actual = checkNotNull(result.exceptionOrNull())
                check(actual.javaClass == failure.javaClass)
                check(actual.message == failure.message)
                check(generateSequence(actual) { it.cause }.any { it === failure })
            }
        }
    }

    @Test
    fun cancellationCancelsCall() = runBlocking {
        MockWebServer().use { server ->
            // Wait for cancellation to close the socket instead of sleeping through server shutdown.
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val canceled = CountDownLatch(1)
            val client = OkHttpClient.Builder()
                .readTimeout(30, TimeUnit.SECONDS)
                .eventListener(object : EventListener() {
                    override fun canceled(call: Call) {
                        canceled.countDown()
                    }
                })
                .build()
            val request = Request.Builder().url(server.url("/slow")).build()
            val task = async(Dispatchers.IO) {
                client.executeCancellable(request) { it.body!!.string() }
            }
            try {
                check(server.takeRequest(5, TimeUnit.SECONDS)?.path == "/slow")
                check(!task.isCompleted)
                task.cancel()
                check(runCatching { task.await() }.exceptionOrNull() is CancellationException)
                check(canceled.await(5, TimeUnit.SECONDS))
            } finally {
                task.cancel()
            }
        }
    }
}
