package org.bakasu.bakasu.data.network

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.companion.CompanionBridgeRepository
import org.bakasu.bakasu.data.companion.isValidHandoff
import org.bakasu.bakasu.domain.model.BridgeAction
import org.bakasu.bakasu.domain.model.BridgeException
import org.bakasu.bakasu.domain.model.BridgeFailure
import org.bakasu.bakasu.wear.R as AppR

enum class LinkTarget { WEBVIEW, BROWSER, PHONE }

enum class LinkFailure(@param:StringRes val resId: Int) {
    UNSUPPORTED_URL(R.string.wear_link_open_failed),
    WEBVIEW_UNAVAILABLE(R.string.wear_link_open_failed),
    BROWSER_FAILED(AppR.string.wear_browser_open_failed),
}

class LinkException(val reason: LinkFailure, cause: Throwable? = null, val phoneFailure: BridgeFailure? = null) : Exception(reason.name, cause)

data class LinkResolution(val target: LinkTarget, val remaining: List<LinkTarget>, val phoneFailure: BridgeFailure? = null)

private fun linkTargets(mode: String): List<LinkTarget> = when (mode) {
    "phone" -> listOf(LinkTarget.PHONE)
    "webview" -> listOf(LinkTarget.BROWSER, LinkTarget.WEBVIEW)
    else -> listOf(LinkTarget.PHONE, LinkTarget.WEBVIEW, LinkTarget.BROWSER)
}

private fun webUiTargets(mode: String): List<LinkTarget> = when (mode) {
    "phone" -> listOf(LinkTarget.PHONE)
    "webview" -> listOf(LinkTarget.WEBVIEW)
    else -> listOf(LinkTarget.PHONE, LinkTarget.WEBVIEW)
}

private suspend fun resolveLink(
    targets: List<LinkTarget>,
    previousPhoneFailure: BridgeFailure? = null,
    open: suspend (LinkTarget) -> Unit,
): LinkResolution {
    var phoneFailure = previousPhoneFailure
    var lastFailure = LinkFailure.WEBVIEW_UNAVAILABLE
    for ((index, target) in targets.withIndex()) {
        try {
            open(target)
            return LinkResolution(target, targets.drop(index + 1), phoneFailure)
        } catch (error: BridgeException) {
            if (error.reason in setOf(BridgeFailure.PERMISSION, BridgeFailure.REJECTED, BridgeFailure.RESULT_UNKNOWN)) throw error
            phoneFailure = error.reason
            if (target == targets.last()) throw error
        } catch (error: LinkException) {
            lastFailure = error.reason
        }
    }
    throw LinkException(lastFailure, phoneFailure = phoneFailure)
}

class LinkRepository(private val application: Application, private val bridge: CompanionBridgeRepository) {
    private fun openBrowser(url: String) {
        val uri = url.toUri()
        if (!hasBrowser(uri)) throw LinkException(LinkFailure.BROWSER_FAILED)
        try {
            application.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (error: Exception) {
            throw LinkException(LinkFailure.BROWSER_FAILED, error)
        }
    }

    fun openExternal(url: String): Result<Unit> = runCatching {
        val uri = url.toUri()
        require(uri.scheme !in setOf(null, "javascript", "data", "file", "content"))
        val intent = if (uri.scheme == "intent") Intent.parseUri(url, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, uri)
        intent.action = Intent.ACTION_VIEW
        intent.component = null
        intent.selector = null
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        application.startActivity(intent)
    }

    fun hasWebView(): Boolean = application.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW) &&
        runCatching { WebViewCompat.getCurrentWebViewPackage(application) != null }.getOrDefault(false)

    private fun hasBrowser(uri: Uri): Boolean {
        val view = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        return application.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY).any {
            it.activityInfo.exported && it.activityInfo.packageName != "android" && it.activityInfo.packageName != application.packageName
        }
    }

    suspend fun resolve(url: String, mode: String): LinkResolution = continueLink(url, linkTargets(mode), reportPhoneFailure = mode == "phone")

    suspend fun continueLink(
        url: String,
        targets: List<LinkTarget>,
        phoneFailure: BridgeFailure? = null,
        reportPhoneFailure: Boolean = false,
    ): LinkResolution = withContext(Dispatchers.IO) {
        if (!isValidHandoff(BridgeAction.LINK, url)) throw LinkException(LinkFailure.UNSUPPORTED_URL)
        resolveLink(targets, phoneFailure) { target ->
            when (target) {
                LinkTarget.BROWSER -> openBrowser(url)
                LinkTarget.WEBVIEW -> if (!hasWebView()) throw LinkException(LinkFailure.WEBVIEW_UNAVAILABLE)
                LinkTarget.PHONE -> bridge.handoff(BridgeAction.LINK, url, reportFailure = reportPhoneFailure)
            }
        }
    }

    suspend fun resolveWebUi(moduleId: String, moduleName: String, mode: String): LinkResolution = withContext(Dispatchers.IO) {
        resolveLink(webUiTargets(mode)) { target ->
            when (target) {
                LinkTarget.PHONE -> bridge.handoff(BridgeAction.WEBUI, moduleId, moduleName, reportFailure = mode == "phone")
                LinkTarget.WEBVIEW -> if (!hasWebView()) throw LinkException(LinkFailure.WEBVIEW_UNAVAILABLE)
                LinkTarget.BROWSER -> error("Module WebUI requires the manager WebView")
            }
        }
    }
}
