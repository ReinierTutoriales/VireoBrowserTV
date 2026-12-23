package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.app.Application
import android.net.Uri
import com.reiniertutoriales.vireobrowsertv.Config
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RoboConfig

@RunWith(RobolectricTestRunner::class)
@RoboConfig(application = Application::class, sdk = [28])
class BridgePagePolicyTest {
    @Test fun staticHomeIsIsolatedWithoutExcludingYouTubeOrOtherWebPages() {
        assertTrue(BridgePagePolicy.isPackagedHomePage(Uri.parse(Config.HOME_PAGE_URL)))
        assertTrue(BridgePagePolicy.isPackagedHomePage(Uri.parse(Config.HOME_PAGE_URL + "index.html")))
        listOf("https://www.youtube.com/watch?v=test", "https://m.youtube.com/", "https://duckduckgo.com/?q=test",
            "https://en.wikipedia.org/", "https://example.com/?url=" + Config.HOME_PAGE_URL,
            "https://vireobrowsertv.invalid.evil.example/appcontent/home/",
            Config.HOME_PAGE_URL + "../outside",
            Config.HOME_PAGE_URL + "%2e%2e/outside",
            Config.HOME_PAGE_URL + "index.html?unexpected=1",
            Config.HOME_PAGE_URL + "index.html#fragment",
            "https://user@vireobrowsertv.invalid/appcontent/home/index.html",
            "https://user:password@vireobrowsertv.invalid/appcontent/home/index.html").forEach {
            assertFalse(it, BridgePagePolicy.isPackagedHomePage(Uri.parse(it)))
        }
    }

    @Test fun downloadedBlobMustComeFromAWebDocumentNotTheSyntheticHomeOrigin() {
        assertTrue(BridgePagePolicy.isNormalWebPage(Uri.parse("https://example.com/page")))
        listOf(Config.HOME_PAGE_URL, Config.HOME_PAGE_URL + "index.html", "about:home", "file:///android_asset/", "http:opaque", "https://", "data:text/html,hello").forEach {
            assertFalse(it, BridgePagePolicy.isNormalWebPage(Uri.parse(it)))
        }
    }
}
