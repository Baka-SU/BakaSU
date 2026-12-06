package org.bakasu.bakasu.data.module.actions

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException

internal fun artifactDownloadReason(error: Exception): String = when (error) {
    is HttpError -> "HTTP ${error.code}"
    is RateLimited -> error.message ?: "GitHub rate limit"
    is SocketTimeoutException -> "connection or read timed out"
    is UnknownHostException -> "DNS lookup failed"
    is SSLException -> "TLS connection failed"
    is IOException -> "I/O failure"
    else -> "Download failed"
}

internal class ArtifactDownloadAttempt {
    var usedNightly = false
    var githubFailure: IllegalStateException? = null

    fun failure(error: Exception, detail: String? = null): IllegalStateException {
        val prior = githubFailure
        val message = buildString {
            if (prior != null) append("GitHub download failed (${artifactDownloadReason(prior)}); ")
            append(if (usedNightly) "nightly.link" else "GitHub")
            append(" download failed (${artifactDownloadReason(error)})")
            if (detail != null) {
                append("; ").append(detail)
            } else if (usedNightly && prior == null) {
                append("; add a GitHub token in Settings to try downloading directly")
            }
        }
        return IllegalStateException(message, error).apply {
            if (prior != null) addSuppressed(prior)
        }
    }

    suspend fun <T> run(
        download: suspend () -> T,
        revalidate: suspend () -> Boolean,
        beforeRetry: () -> Unit,
    ): T = try {
        download()
    } catch (e: HttpError) {
        // A nightly.link 410 is not proof that GitHub's artifact has expired.
        if (e.code != 404 && !(usedNightly && e.code == 410)) {
            if (usedNightly) throw failure(e)
            if (e.code == 410) throw failure(e, "refresh or select another build")
            throw e
        }
        val current = try {
            revalidate()
        } catch (missing: HttpError) {
            throw failure(e, "GitHub artifact revalidation failed (${artifactDownloadReason(missing)}); refresh or select another build").apply {
                addSuppressed(missing)
            }
        } catch (limited: RateLimited) {
            throw failure(e, "GitHub artifact revalidation failed (${artifactDownloadReason(limited)})").apply {
                addSuppressed(limited)
            }
        } catch (network: IOException) {
            throw failure(e, "GitHub artifact revalidation failed (${artifactDownloadReason(network)})").apply {
                addSuppressed(network)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (wrapped: IllegalStateException) {
            // Metadata transport wraps IOException; do not intercept unrelated errors or cancellation.
            val network = wrapped.cause as? IOException ?: throw wrapped
            throw failure(e, "GitHub artifact revalidation failed (${artifactDownloadReason(network)})").apply {
                addSuppressed(wrapped)
            }
        }
        if (!current) throw failure(e, "GitHub did not confirm the same active artifact; refresh or select another build")
        beforeRetry()
        try {
            download()
        } catch (again: HttpError) {
            if (usedNightly) throw failure(again)
            if (again.code == 404 || again.code == 410) throw failure(again, "refresh or select another build")
            throw again
        } catch (network: IOException) {
            throw failure(network)
        }
    } catch (network: IOException) {
        throw failure(network)
    }
}
