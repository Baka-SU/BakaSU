package org.bakasu.bakasu.data.module.actions

import androidx.annotation.StringRes
import java.time.Instant
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.ActionsFailure

internal const val ACTIONS_PAGE_SIZE = 100
internal const val ACTIONS_RUN_PAGES = 5
internal const val ACTIONS_ARTIFACT_PAGES = 3
internal const val ACTIONS_INVESTIGATIONS = 10
internal const val ACTIONS_CACHE_ENTRIES = 512
internal const val ACTIONS_CACHE_BYTES = 32L * 1024 * 1024
internal const val MINUTE = 60_000L

// One charge for a run, irrespective of the number of network requests it needs.
// Cached responses do not call beforeRequest(). Each search owns its own budget.
internal class RunInvestigations(private val limit: Int = ACTIONS_INVESTIGATIONS) {
    private val investigated = mutableSetOf<Long>()
    fun beforeRequest(runId: Long) {
        if (runId in investigated) return
        if (investigated.size >= limit) {
            throw IncompleteActionsSearch(R.string.actions_search_limit, limit)
        }
        investigated += runId
    }
}
internal class IncompleteActionsSearch(@StringRes id: Int, limit: Int) : ActionsFailure(id, limit)
internal fun newerRun(run: Long, attempt: Int, oldRun: Long, oldAttempt: Int) = run > oldRun || (run == oldRun && attempt > oldAttempt)
private val nextRelation = Regex(";\\s*rel\\s*=\\s*\"next\"")
internal fun hasNextPage(link: String?) = link.orEmpty().split(',').any(nextRelation::containsMatchIn)
internal fun exactArtifactName(pattern: String) = pattern.takeUnless { '*' in it || '?' in it }
internal fun freshResponse(now: Long, time: Long, ttl: Long, refreshBefore: Long = 0L) = time >= refreshBefore && now >= time && now - time < ttl

internal enum class RateKind { PRIMARY, SECONDARY }
internal fun rateKind(code: Int, remaining: String?, retryAfter: String?, message: String): RateKind? {
    if (code != 403 && code != 429) return null
    if (remaining == "0") return RateKind.PRIMARY
    if (code == 429 || retryAfter != null || message.contains("secondary rate limit", true) ||
        message.contains("abuse detection", true)
    ) {
        return RateKind.SECONDARY
    }
    return null
}
internal fun rateDelay(kind: RateKind, now: Long, retryAfter: String?, reset: String?, backoff: Long): Long {
    val retry = retryAfter?.toLongOrNull()?.takeIf { it in 0..Long.MAX_VALUE / 1000 }?.times(1000)
    val primary = if (kind == RateKind.PRIMARY) reset?.toLongOrNull()?.takeIf { it in 0..Long.MAX_VALUE / 1000 }?.times(1000)?.minus(now) else null
    return maxOf(1000L, retry ?: 0L, primary ?: 0L, if (retry == null && primary == null) backoff else 0L)
}

internal fun validCreatedAt(value: String): String? = runCatching { java.time.Instant.parse(value).toString() }.getOrNull()
