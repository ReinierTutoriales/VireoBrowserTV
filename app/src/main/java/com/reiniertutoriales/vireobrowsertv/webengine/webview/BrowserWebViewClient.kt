package com.reiniertutoriales.vireobrowsertv.webengine.webview

import com.reiniertutoriales.vireobrowsertv.utils.AppLanguages
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.util.Log
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import com.reiniertutoriales.vireobrowsertv.Config
import com.reiniertutoriales.vireobrowsertv.adblock.AdblockRequestClassifier
import java.io.IOException
import java.net.URLConnection

/**
 * Navigation and loading of one page: popup and tab-under guards, the packaged home page,
 * ad blocking, page lifecycle, certificate errors and HTTP authentication ([HttpAuthPrompts]).
 */
internal class BrowserWebViewClient(private val view: BrowserWebView) : WebViewClient() {
    // Capture on construction; request interception runs off the WebView UI thread.
    private val resourceContext = view.context.applicationContext
    private val window get() = view.window
    private val engine get() = view.engine
    private val authPrompts = HttpAuthPrompts { this.view.context }
    private val topLevel = TopLevelLoad()

    fun dismissAuthPrompt() = authPrompts.dismiss()

    /** The top-level load became a download: no page will be shown for it. */
    fun onTopLevelLoadEnded() = topLevel.ended()

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (request.isForMainFrame) {
            // A popunder's redirect chain (ad network, then advertiser) arrives here.
            if (engine.onPopupNavigation(request.url)) return true
            // Links, scripts and redirects only: loadUrl() from the address bar never comes here.
            if (engine.isTabUnderAd(request.url)) return true
        }
        val handled = window?.interceptNavigation(request.url.toString(), request.hasGesture()) == true
        if (!handled && request.isForMainFrame) topLevel.requested(request.url)
        return handled
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        // window.open(url) loads its first document without shouldOverrideUrlLoading.
        if (request.isForMainFrame && engine.onPopupNavigation(request.url)) return BlockedResponses.blocked()
        if (request.isForMainFrame) {
            topLevel.requested(request.url)
            engine.networkFailure.requested()
        }
        val page = this.view.currentOriginalUrl
        val fromHome = BridgePagePolicy.isPackagedHomePage(page)
        if (fromHome) StartPageAssets.shouldInterceptRequest(request)?.let { return it }
        // A history request can reach interception before onPageStarted updates the current page.
        if (fromHome || request.isForMainFrame) {
            val homeAsset = safeHomeAssetPath(request.url.toString())
            if (homeAsset != null && (fromHome || homeAsset == HomePage.FILE)) {
                return homePageAsset(homeAsset) ?: super.shouldInterceptRequest(view, request)
            }
        }
        val target = engine.blocking
        if (page == null || target?.blocksAds != true) return super.shouldInterceptRequest(view, request)
        val url = request.url
        val headers = request.requestHeaders.orEmpty()
        val method = request.method ?: "GET"
        val mainFrame = request.isForMainFrame
        val type = AdblockRequestClassifier.classify(url, headers, mainFrame, method)
        if (type == "ping") {
            this.view.countBlockedAd()
            return BlockedResponses.blocked()
        }
        val site = AdblockRequestClassifier.pageContext(url, page, mainFrame, headers)
        val verdict = target.adVerdict(url, type, site, method)
        if (!verdict.blocked) return super.shouldInterceptRequest(view, request)
        this.view.countBlockedAd()
        return BlockedResponses.answer(resourceContext, url, headers, type, verdict, method)
    }

    /** The packaged home page is served from assets/pages/home under its own https address. */
    private fun homePageAsset(relative: String): WebResourceResponse? {
        if (relative == HomeFavorites.PATH) return HomeFavorites.response()
        val path = "pages/home/$relative"
        if (relative == HomePage.FILE) return HomePage.response(AppLanguages.localized(resourceContext), path)
        return try {
            WebResourceResponse(URLConnection.guessContentTypeFromName(path) ?: "application/octet-stream", "UTF-8", resourceContext.assets.open(path))
        } catch (_: IOException) {
            Log.w(BrowserWebView.TAG, "Home page asset not found: $path")
            null
        }
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        authPrompts.dismiss()
        topLevel.committed(url.toUri())
        this.view.onDocumentStarted(url)
        engine.onPageStarted(url)
        this.view.onDocumentStartReported(url)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        window?.onPageFinished(url)
        engine.onPopupPageFinished(url)
        this.view.onDocumentFinished(url)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        logStream(request.url) { "transport=${error.errorCode}" }
        if (request.isForMainFrame) {
            topLevel.ended()
            val url = request.url.toString()
            if (engine.networkFailure.failed(url, error.errorCode)) window?.onMainFrameNetworkError(url)
        }
        super.onReceivedError(view, request, error)
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        logStream(request.url) { "http=${response.statusCode}" }
        super.onReceivedHttpError(view, request, response)
    }

    /** Video stream failures are the ones worth a log line, within a budget. */
    private inline fun logStream(url: Uri, detail: () -> String) {
        val kind = StreamDiagnostics.kind(url) ?: return
        if (view.streamLogBudget.allow()) Log.w(BrowserWebView.LOG_TAG, "Stream $kind ${detail()} host=${url.host}")
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean = engine.onRenderProcessGone(view)

    // WebView must cancel every certificate error, not ask the user to override it.
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        val failedUrl = error.url
        Log.e(BrowserWebView.TAG, "Certificate error for ${failedUrl?.toUri()?.host}")
        val page = topLevel.loading ?: this.view.currentOriginalUrl
        // The callback has no frame flag. Do not replace the page for a different resource URL.
        if (failedUrl != null && CertificateWarningPage.matchesPage(failedUrl, page?.toString())) {
            topLevel.ended()
            this.view.showCertificateErrorPage(failedUrl, error.primaryError, error.certificate?.toString().orEmpty())
        }
    }

    override fun onScaleChanged(view: WebView?, oldScale: Float, newScale: Float) {
        super.onScaleChanged(view, oldScale, newScale)
        window?.onScale(newScale)
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String, isReload: Boolean) {
        if (!isReload) window?.onVisited(url)
    }

    override fun onReceivedHttpAuthRequest(view: WebView?, handler: HttpAuthHandler?, host: String?, realm: String?) {
        handler ?: return
        requestHttpAuth(host, realm, object : HttpAuthPrompts.Answer {
            override fun proceed(user: String, password: String) = handler.proceed(user, password)
            override fun cancel() = handler.cancel()
        })
    }

    internal fun requestHttpAuth(host: String?, realm: String?, answer: HttpAuthPrompts.Answer) {
        // A popup opener can remain alive while its window belongs to another tab.
        if (window == null || !engine.ownsView(view)) return answer.cancel()
        authPrompts.request(host, realm, topLevel.shown, topLevel.loading, answer)
    }
}

/** Reject traversal, encoded separators, queries and fragments before addressing local assets. */
internal fun safeHomeAssetPath(address: String): String? {
    val uri = runCatching { address.toUri() }.getOrNull() ?: return null
    val base = Config.HOME_PAGE_URL.toUri()
    if (!uri.scheme.equals(base.scheme, true) || !uri.host.equals(base.host, true) ||
        uri.port != base.port || uri.encodedUserInfo != null ||
        uri.encodedQuery != null || uri.encodedFragment != null) return null
    val basePath = base.encodedPath.orEmpty()
    val path = uri.encodedPath.orEmpty()
    if (!path.startsWith(basePath)) return null
    val encoded = path.removePrefix(basePath)
    if (encoded.isEmpty() || encoded == "/") return "index.html"
    if (encoded.startsWith("/") || encoded.contains('%') || encoded.contains('\\') ||
        encoded.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
    return encoded
}

