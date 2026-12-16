package org.bakasu.bakasu.ui.wear.screen.webui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.OpenExternalLinkUseCase
import org.bakasu.bakasu.ui.wear.component.Background
import org.bakasu.bakasu.ui.wear.component.EdgeProgressIndicator
import org.bakasu.bakasu.ui.wear.component.LoadFailureScreen
import org.bakasu.bakasu.ui.wear.component.LoadingIndicator
import org.bakasu.bakasu.ui.wear.component.PageWebView
import org.bakasu.bakasu.ui.wear.component.SwipeToDismissBox
import org.bakasu.bakasu.ui.wear.component.ViewportWebView
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserPage(
    url: String,
    onBack: () -> Unit,
    onBackChanged: ((() -> Unit)?) -> Unit,
    onOpened: () -> Unit = {},
    onUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    var loadProgress by remember(url, attempt) { mutableIntStateOf(0) }
    val openExternal = koinInject<OpenExternalLinkUseCase>()
    val failedMessage = stringResource(R.string.wear_link_open_failed)
    val currentOnOpened by rememberUpdatedState(onOpened)
    val session = remember(url, attempt) {
        BrowserSession(
            onOpened = { currentOnOpened() },
            onExternal = {
                openExternal(it).onFailure {
                    makeText(context, failedMessage, LENGTH_SHORT).show()
                }
            },
        )
    }
    val webView = if (session.unavailable) {
        null
    } else {
        remember(session) {
            runCatching {
                ViewportWebView(context).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            loadProgress = newProgress
                        }
                    }
                    webViewClient = session
                }
            }.getOrNull()
        }
    }
    if (webView == null) {
        if (!session.opened && attempt == 0) {
            LaunchedEffect(url) { onUnavailable() }
            return
        }
        SwipeToDismissBox(onDismissed = onBack) { background ->
            if (!background) {
                Background {
                    LoadFailureScreen(stringResource(AppR.string.wear_browser_load_failed), onBack, { attempt++ })
                }
            }
        }
        return
    }
    DisposableEffect(webView) {
        var loaded = false
        val listener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (!loaded && view.width > 0 && view.height > 0) {
                loaded = true
                webView.loadUrl(url)
            }
        }
        webView.addOnLayoutChangeListener(listener)
        onDispose {
            webView.removeOnLayoutChangeListener(listener)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }
    var webBack by remember(webView) { mutableStateOf<(() -> Unit)?>(null) }
    SwipeToDismissBox(onDismissed = { webBack?.invoke() ?: onBack() }) { background ->
        if (!background) {
            Box(Modifier.fillMaxSize()) {
                PageWebView(
                    webView,
                    onExit = onBack,
                    onBackChanged = {
                        webBack = it
                        onBackChanged(it)
                    },
                    enabled = session.opened && !session.pageFailed,
                )
                if (session.pageFailed) {
                    Background {
                        LoadFailureScreen(stringResource(AppR.string.wear_browser_load_failed), onBack, { attempt++ })
                    }
                } else if (loadProgress < 100) {
                    if (session.opened) {
                        val fraction = loadProgress / 100f
                        EdgeProgressIndicator({ fraction }, Modifier.progressSemantics(fraction))
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                }
            }
        }
    }
}

private class BrowserSession(private val onOpened: () -> Unit, private val onExternal: (String) -> Unit) : WebViewClient() {
    var opened by mutableStateOf(false)
        private set
    var unavailable by mutableStateOf(false)
        private set
    var pageFailed by mutableStateOf(false)
        private set

    private var loadFailed = false

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (request.url.scheme in setOf("http", "https", "about", "data")) return false
        if (request.isForMainFrame) onExternal(request.url.toString())
        return true
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        loadFailed = false
    }

    override fun onPageCommitVisible(view: WebView, url: String) {
        if (unavailable || loadFailed) return
        pageFailed = false
        if (opened) return
        opened = true
        onOpened()
    }

    private fun failLoad() {
        loadFailed = true
        if (opened) pageFailed = true else unavailable = true
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) failLoad()
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
        if (request.isForMainFrame) failLoad()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        unavailable = true
        return true
    }
}
