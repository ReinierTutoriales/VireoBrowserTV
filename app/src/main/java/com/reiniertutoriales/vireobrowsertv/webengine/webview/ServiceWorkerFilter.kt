package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewFeature
import com.reiniertutoriales.vireobrowsertv.adblock.AdVerdict
import com.reiniertutoriales.vireobrowsertv.adblock.AdblockRequestClassifier

/**
 * Ad blocking for requests a service worker makes. Once a worker controls a site, the page's own
 * requests go through it and never reach [BrowserWebViewClient]; WebView reports them here, on a
 * background thread and without a tab. Requests whose site is unknown (no web Referer or Origin) pass: the
 * party of the request cannot be decided. Blocked counts per tab do not include these requests.
 */
internal class ServiceWorkerFilter(context: Context, private val policy: () -> Policy?) : ServiceWorkerClientCompat() {
    /** The blocker's answers; the window installs one while it lives and removes it when destroyed. */
    interface Policy {
        /** Whether ads are blocked for the site at this address. Called off the main thread. */
        fun blocksAds(site: Uri): Boolean
        /** Whether the request is blocked, with its `$redirect` resource if the lists name one. */
        fun verdict(url: Uri, type: String?, site: Uri, method: String = "GET"): AdVerdict
    }

    /**
     * The shown tab's blocker choice, published whole from the main thread so worker threads never
     * read the tab's mutable fields. [tabChoice] applies only to the shown tab's own [host].
     */
    data class ShownSite(val host: String?, val tabChoice: Boolean?) {
        fun blocks(site: Uri, byDefault: Boolean): Boolean {
            val same = host != null && host.equals(site.host, ignoreCase = true)
            return (if (same) tabChoice else null) ?: byDefault
        }

        companion object {
            val NONE = ShownSite(null, null)
        }
    }

    private val appContext = context.applicationContext

    override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
        val rules = policy() ?: return null
        val url = request.url
        if (url.scheme != "https" && url.scheme != "http") return null
        val headers = request.requestHeaders.orEmpty()
        total.incrementAndGet()
        val site = AdblockRequestClassifier.serviceWorkerContext(headers)
        if (site == null) { unknown.incrementAndGet(); Log.w("Contadores", "sinsitio ${request.method} ${url.host} ${url.lastPathSegment?.substringAfterLast('.', "-")?.take(8)} ${headers.keys.sorted()}"); return null }
        if (!rules.blocksAds(site)) return null
        val method = request.method ?: "GET"
        val type = AdblockRequestClassifier.classify(url, headers, mainFrame = false, method = method)
        if (type == "ping") return BlockedResponses.blocked()
        val verdict = rules.verdict(url, type, site, method)
        if (!verdict.blocked) return null
        return BlockedResponses.answer(appContext, url, headers, type, verdict, method)
    }

    companion object {
        private const val TAG = "ServiceWorkerFilter"
        private val total = java.util.concurrent.atomic.AtomicInteger()
        private val unknown = java.util.concurrent.atomic.AtomicInteger()
        fun report() = "sw=${total.get()} swsinsitio=${unknown.get()}"

        /** Read on WebView's worker threads; null lets every request through. */
        @Volatile var policy: Policy? = null
        internal var installed = false
            private set

        /** No access to device files or other apps' content from service workers, matching [PageSettings]. */
        internal fun sandbox(
            supportsFeature: (String) -> Boolean = WebViewFeature::isFeatureSupported,
            setAllowContentAccess: (Boolean) -> Unit,
            setAllowFileAccess: (Boolean) -> Unit,
        ) {
            if (supportsFeature(WebViewFeature.SERVICE_WORKER_CONTENT_ACCESS)) setAllowContentAccess(false)
            if (supportsFeature(WebViewFeature.SERVICE_WORKER_FILE_ACCESS)) setAllowFileAccess(false)
        }

        /**
         * Registers the process's filter once, on the main thread, after a WebView was created (so
         * the provider and the private data directory are ready). False when the provider cannot
         * intercept service workers or registering fails; browsing goes on either way.
         */
        @android.annotation.SuppressLint("RequiresFeature")
        fun install(context: Context): Boolean {
            if (installed) return true
            return try {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) ||
                    !WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)) return false
                val controller = ServiceWorkerControllerCompat.getInstance()
                val settings = controller.serviceWorkerWebSettings
                sandbox(
                    setAllowContentAccess = { settings.allowContentAccess = it },
                    setAllowFileAccess = { settings.allowFileAccess = it },
                )
                controller.setServiceWorkerClient(ServiceWorkerFilter(context) { policy })
                installed = true
                true
            } catch (error: Throwable) {
                Log.w(TAG, "Service worker filtering unavailable", error)
                false
            }
        }
    }
}
