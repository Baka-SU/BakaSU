package org.bakasu.bakasu.data.module.actions

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsFailure
import org.bakasu.bakasu.domain.model.ActionsMessage

internal fun artifactDownloadReason(error: Exception): ActionsMessage = when (error) {
    is HttpError -> ActionsMessage(R.string.actions_http_status, listOf(error.code))
    is RateLimited -> error.reason
    is SocketTimeoutException -> ActionsMessage(R.string.actions_timeout)
    is UnknownHostException -> ActionsMessage(R.string.actions_dns)
    is SSLException -> ActionsMessage(R.string.actions_tls)
    is IOException -> ActionsMessage(R.string.actions_io)
    else -> ActionsMessage(R.string.actions_download_error)
}

internal class ArtifactDownloadAttempt {
    var usedNightly = false
    var githubFailure: IllegalStateException? = null

    private fun failure(error: Exception, recheck: Exception? = null, retry: Boolean = false, unconfirmed: Boolean = false): ActionsFailure {
        val prior = githubFailure
        val reason = artifactDownloadReason(error)
        var message = if (prior != null) {
            ActionsMessage(R.string.actions_download_both, listOf(artifactDownloadReason(prior), reason))
        } else {
            ActionsMessage(R.string.actions_download_from, listOf(if (usedNightly) "nightly.link" else "GitHub", reason))
        }
        if (recheck != null) {
            val cause = recheck.cause as? IOException ?: recheck
            message = ActionsMessage(R.string.actions_recheck_failed, listOf(message, artifactDownloadReason(cause)))
        }
        message = when {
            unconfirmed -> ActionsMessage(R.string.actions_unconfirmed, listOf(message))
            retry -> ActionsMessage(R.string.actions_try_another, listOf(message))
            usedNightly && prior == null && recheck == null -> ActionsMessage(R.string.actions_try_direct, listOf(message))
            else -> message
        }
        return ActionsFailure(message, cause = error).apply {
            if (prior != null) addSuppressed(prior)
            if (recheck != null) addSuppressed(recheck)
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
            if (e.code == 410) throw failure(e, retry = true)
            throw e
        }
        val current = try {
            revalidate()
        } catch (missing: HttpError) {
            throw failure(e, recheck = missing, retry = true)
        } catch (limited: RateLimited) {
            throw failure(e, recheck = limited)
        } catch (network: IOException) {
            throw failure(e, recheck = network)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (wrapped: IllegalStateException) {
            if (wrapped.cause !is IOException) throw wrapped
            throw failure(e, recheck = wrapped)
        }
        if (!current) throw failure(e, unconfirmed = true)
        beforeRetry()
        try {
            download()
        } catch (again: HttpError) {
            if (usedNightly) throw failure(again)
            if (again.code == 404 || again.code == 410) throw failure(again, retry = true)
            throw again
        } catch (network: IOException) {
            throw failure(network)
        }
    } catch (network: IOException) {
        throw failure(network)
    }
}
