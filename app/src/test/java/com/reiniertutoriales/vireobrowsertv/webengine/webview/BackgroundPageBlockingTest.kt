package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.net.Uri
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebResourceRequest
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.adblock.AdVerdict
import com.reiniertutoriales.vireobrowsertv.model.BrowserTab
import com.reiniertutoriales.vireobrowsertv.webengine.PageWindow
import com.reiniertutoriales.vireobrowsertv.widgets.cursor.PointerLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import java.lang.reflect.Proxy

/** A pop-up's opener runs on behind it; its requests and navigations are still filtered. */
@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class BackgroundPageBlockingTest {
    private class Request(private val address: String, private val mainFrame: Boolean,
        private val headers: Map<String, String> = emptyMap(), private val verb: String = "GET") : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(address)
        override fun isForMainFrame() = mainFrame
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = verb
        override fun getRequestHeaders() = headers
    }

    private fun isAd(url: Any?) = (url as Uri).host == "ads.test"

    private val window = Proxy.newProxyInstance(PageWindow::class.java.classLoader, arrayOf(PageWindow::class.java)) { _, method, args ->
        when (method.name) {
            "getBlocksAds" -> true
            "getBlocksDialogs" -> false
            "adVerdict" -> if (isAd(args[0])) AdVerdict.BLOCK else AdVerdict.ALLOW
            "isTabUnderAd" -> isAd(args[0])
            "interceptNavigation" -> false
            else -> null
        }
    } as PageWindow

    @Test fun aPageThatIsNotShownCannotOpenDialogsOverTheOneThatIs() {
        val app = RuntimeEnvironment.getApplication()
        val engine = WebViewPageEngine(BrowserTab())
        try {
            val page = engine.createView(app) as BrowserWebView
            val chrome = page.webChromeClient!!
            fun answered(show: (JsPromptResult) -> Boolean): Boolean {
                val result = Shadow.newInstanceOf(JsPromptResult::class.java)
                return show(result).also { assertEquals("Cancelled, so its script goes on", it, shadowOf(result as JsResult).wasCancelled()) }
            }
            fun allDialogs() = listOf(
                answered { chrome.onJsAlert(page, "https://site.test/", "text", it) },
                answered { chrome.onJsConfirm(page, "https://site.test/", "text", it) },
                answered { chrome.onJsPrompt(page, "https://site.test/", "text", "", it) },
            )
            assertEquals("A pop-up still being checked", listOf(true, true, true), allDialogs())
            engine.attach(window, PointerLayout(app))
            assertEquals("The shown page keeps its dialogs", listOf(false, false, false), allDialogs())
            engine.detach(destroyView = false)
            assertEquals("The opener behind its pop-up", listOf(true, true, true), allDialogs())
        } finally { engine.detach(destroyView = true) }
    }

    @Test fun anOpenerSetAsideForItsPopupIsStillFiltered() {
        val app = RuntimeEnvironment.getApplication()
        val engine = WebViewPageEngine(BrowserTab())
        try {
            val page = engine.createView(app) as BrowserWebView
            val client = page.webViewClient
            page.currentOriginalUrl = Uri.parse("https://site.test/")
            engine.attach(window, PointerLayout(app))
            engine.detach(destroyView = false)
            assertTrue("The opener may not send its own tab to an ad",
                client.shouldOverrideUrlLoading(page, Request("https://ads.test/go", mainFrame = true)))
            assertFalse(client.shouldOverrideUrlLoading(page, Request("https://site.test/next", mainFrame = true)))
            assertEquals(403, client.shouldInterceptRequest(page, Request("https://ads.test/tag.js", mainFrame = false))!!.statusCode)
            assertNull(client.shouldInterceptRequest(page, Request("https://site.test/app.js", mainFrame = false)))
        } finally { engine.detach(destroyView = true) }
        assertNull("A destroyed page keeps no window", engine.blocking)
    }

    @Test fun aLinkPingNeverLeavesEvenWhenNoListKnowsItsAddress() {
        val app = RuntimeEnvironment.getApplication()
        val engine = WebViewPageEngine(BrowserTab())
        try {
            val page = engine.createView(app) as BrowserWebView
            page.currentOriginalUrl = Uri.parse("https://site.test/")
            engine.attach(window, PointerLayout(app))
            val ping = Request("https://site.test/click", mainFrame = false,
                headers = mapOf("Ping-To" to "https://other.test/", "Content-Type" to "text/ping"), verb = "POST")
            assertEquals(403, page.webViewClient.shouldInterceptRequest(page, ping)!!.statusCode)
            assertNull(page.webViewClient.shouldInterceptRequest(page, Request("https://site.test/click", mainFrame = false, verb = "POST")))
        } finally { engine.detach(destroyView = true) }
    }

    @Test fun aHeadProbeOfAReplacedLibraryReadsTheSizeOfTheRealOne() {
        val app = RuntimeEnvironment.getApplication()
        val url = Uri.parse("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js")
        fun size(method: String, address: Uri = url) = BlockedResponses
            .answer(app, address, emptyMap(), "xhr", AdVerdict.BLOCK, method).also { assertNull(it.responseHeaders?.get("Content-Length")) }.data
        assertTrue("WebView announces what is available", size("HEAD").available() > 40_000)
        assertEquals("A HEAD response has no body", -1, size("HEAD").read())
        val image = BlockedResponses.answer(app, Uri.parse("https://ads.test/t.gif"), emptyMap(), "image", AdVerdict.BLOCK, "HEAD")
        assertEquals(0, image.data.available())
        assertEquals(-1, image.data.read())
        assertTrue("The body of a GET has its own size", size("GET").available() in 1..40_000)
        assertEquals("A plain block stays a block", 0, size("HEAD", Uri.parse("https://ads.test/a.js")).available())
    }
}
