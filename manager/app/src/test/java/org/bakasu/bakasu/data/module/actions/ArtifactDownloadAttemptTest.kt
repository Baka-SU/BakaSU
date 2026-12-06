package org.bakasu.bakasu.data.module.actions

import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ArtifactDownloadAttemptTest {
    @Test
    fun nightly410RevalidatesAndRetries() = runBlocking {
        val attempt = ArtifactDownloadAttempt()
        var downloads = 0
        var revalidations = 0
        var cleanups = 0
        val result = attempt.run(
            download = {
                attempt.usedNightly = true
                if (++downloads == 1) throw HttpError(410, "nightly.link")
                "downloaded"
            },
            revalidate = {
                revalidations++
                true
            },
            beforeRetry = { cleanups++ },
        )
        check(result == "downloaded")
        check(downloads == 2 && revalidations == 1 && cleanups == 1)
    }

    @Test
    fun direct410DoesNotRetry() = runBlocking {
        val attempt = ArtifactDownloadAttempt()
        val error = runCatching {
            attempt.run<Unit>(
                download = { throw HttpError(410, "GitHub") },
                revalidate = { error("Unexpected revalidation") },
                beforeRetry = { error("Unexpected retry") },
            )
        }.exceptionOrNull()
        check(error?.message == "GitHub download failed (HTTP 410); refresh or select another build")
    }

    @Test
    fun repeatedNightlyFailureReportsActualStatusAndTokenOption() = runBlocking {
        for (code in listOf(404, 410)) {
            val attempt = ArtifactDownloadAttempt()
            var downloads = 0
            val error = runCatching {
                attempt.run<Unit>(
                    download = {
                        attempt.usedNightly = true
                        downloads++
                        throw HttpError(code, "nightly.link")
                    },
                    revalidate = { true },
                    beforeRetry = {},
                )
            }.exceptionOrNull()
            check(downloads == 2)
            check(error?.message == "nightly.link download failed (HTTP $code); add a GitHub token in Settings to try downloading directly")
        }
    }

    @Test
    fun authenticatedFallbackReportsBothFailures() = runBlocking {
        for (prior in listOf(HttpError(403, "GitHub"), RateLimited("GitHub primary rate limit; retry after tomorrow"))) {
            val attempt = ArtifactDownloadAttempt()
            val error = runCatching {
                attempt.run<Unit>(
                    download = {
                        attempt.githubFailure = prior
                        attempt.usedNightly = true
                        throw HttpError(404, "nightly.link")
                    },
                    revalidate = { true },
                    beforeRetry = {},
                )
            }.exceptionOrNull()
            check(error?.message == "GitHub download failed (${artifactDownloadReason(prior)}); nightly.link download failed (HTTP 404)")
            check(checkNotNull(error).suppressedExceptions.contains(prior))
        }
    }

    @Test
    fun networkFailurePreservesPriorFailureWithoutExposingUrl() = runBlocking {
        for (retry in listOf(false, true)) {
            val attempt = ArtifactDownloadAttempt()
            val prior = HttpError(403, "GitHub")
            var downloads = 0
            val error = runCatching {
                attempt.run<Unit>(
                    download = {
                        attempt.githubFailure = prior
                        attempt.usedNightly = true
                        if (++downloads == 1 && retry) throw HttpError(404, "nightly.link")
                        throw SocketTimeoutException("https://example.com/?signature=secret")
                    },
                    revalidate = { true },
                    beforeRetry = {},
                )
            }.exceptionOrNull()
            check(downloads == if (retry) 2 else 1)
            check(error?.message == "GitHub download failed (HTTP 403); nightly.link download failed (connection or read timed out)")
            check(checkNotNull(error).suppressedExceptions.contains(prior))
        }
    }

    @Test
    fun cancellationIsNotConvertedToDownloadFailure() = runBlocking {
        val attempt = ArtifactDownloadAttempt()
        val error = runCatching {
            attempt.run<Unit>(
                download = {
                    attempt.githubFailure = HttpError(403, "GitHub")
                    attempt.usedNightly = true
                    throw CancellationException("Canceled")
                },
                revalidate = { error("Unexpected revalidation") },
                beforeRetry = { error("Unexpected retry") },
            )
        }.exceptionOrNull()
        check(error is CancellationException)
    }

    @Test
    fun revalidationNetworkFailurePreservesOriginalFailure() = runBlocking {
        val attempt = ArtifactDownloadAttempt()
        val error = runCatching {
            attempt.run<Unit>(
                download = {
                    attempt.usedNightly = true
                    throw HttpError(404, "nightly.link")
                },
                revalidate = { throw IllegalStateException("Metadata request failed", SocketTimeoutException()) },
                beforeRetry = { error("Unexpected retry") },
            )
        }.exceptionOrNull()
        check(error?.message == "nightly.link download failed (HTTP 404); GitHub artifact revalidation failed (connection or read timed out)")
    }

    @Test
    fun unconfirmedArtifactDoesNotRetry() = runBlocking {
        val attempt = ArtifactDownloadAttempt()
        val error = runCatching {
            attempt.run<Unit>(
                download = {
                    attempt.usedNightly = true
                    throw HttpError(410, "nightly.link")
                },
                revalidate = { false },
                beforeRetry = { error("Unexpected retry") },
            )
        }.exceptionOrNull()
        check(error?.message == "nightly.link download failed (HTTP 410); GitHub did not confirm the same active artifact; refresh or select another build")
    }

    @Test
    fun revalidationRateLimitPreservesBothFailures() = runBlocking {
        val attempt = ArtifactDownloadAttempt()
        val error = runCatching {
            attempt.run<Unit>(
                download = {
                    attempt.githubFailure = HttpError(403, "GitHub")
                    attempt.usedNightly = true
                    throw HttpError(410, "nightly.link")
                },
                revalidate = { throw RateLimited("GitHub primary rate limit; retry after tomorrow") },
                beforeRetry = { error("Unexpected retry") },
            )
        }.exceptionOrNull()
        check(error?.message == "GitHub download failed (HTTP 403); nightly.link download failed (HTTP 410); GitHub artifact revalidation failed (GitHub primary rate limit; retry after tomorrow)")
    }
}
