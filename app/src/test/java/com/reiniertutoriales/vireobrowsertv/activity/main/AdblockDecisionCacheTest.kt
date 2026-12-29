package com.reiniertutoriales.vireobrowsertv.activity.main

import android.net.Uri
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.adblock.AdVerdict
import com.reiniertutoriales.vireobrowsertv.adblock.ContentBlocker
import com.reiniertutoriales.vireobrowsertv.adblock.RustAdBlockEngine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class AdblockDecisionCacheTest {
    private class Blocker(var result: Boolean = false) : ContentBlocker {
        var calls = 0
        var fail = false
        override fun shouldBlock(url: Uri, type: String?, baseHost: String): Boolean {
            calls++
            if (fail) throw IllegalStateException("temporary matcher error")
            return result
        }
        override fun serialize(file: File) = true
    }
    private fun install(model: AdBlocker, blocker: ContentBlocker) {
        model.installClient(blocker, "test", generation = null)
    }
    @Test fun repeatedPlaylistsUseOneMatchButContextTypeAndTokensRemainIndependent() {
        val model = AdBlocker(autoLoad = false)
        val blocker = Blocker()
        val url = Uri.parse("https://stream.test/live.m3u8?token=one")
        val page = Uri.parse("https://page.test")
        try {
            install(model, blocker)
            repeat(100) { assertFalse(model.isAd(url, "xhr", page)) }
            assertEquals(1, blocker.calls)
            model.isAd(url, "media", page)
            model.isAd(url, "xhr", Uri.parse("https://other.test"))
            model.isAd(Uri.parse("https://stream.test/live.m3u8?token=two"), "xhr", page)
            assertEquals(4, blocker.calls)
            val updated = Blocker(true)
            install(model, updated)
            assertTrue(model.isAd(url, "xhr", page))
            assertEquals(1, updated.calls)
            model.clear()
            assertFalse(model.isAd(url, "xhr", page))
        } finally { model.clear() }
    }
    /** Counts native matches: [verdicts] answers by host, as one native call would. */
    private class VerdictBlocker(private val verdicts: Map<String, AdVerdict>) : ContentBlocker {
        var matches = 0
        override fun shouldBlock(url: Uri, type: String?, baseHost: String) = error("matched through verdict only")
        override fun verdict(url: Uri, type: String?, page: Uri, method: String): AdVerdict {
            matches++
            return verdicts[url.host] ?: AdVerdict.ALLOW
        }
        override fun serialize(file: File) = true
    }

    @Test fun detectorReportsAndOtherSubdomainsStillReachTheLists() {
        val model = AdBlocker(autoLoad = false)
        val blocker = Blocker(true)
        val page = Uri.parse("https://news.test/")
        val marker = "https://www.adblockanalytics.com/google-adsense.js"
        try {
            install(model, blocker)
            assertFalse(model.isAd(Uri.parse(marker), "script", page))
            for (name in listOf("ads.js", "wp-banners.js"))
                assertFalse(name, model.isAd(Uri.parse("https://www.adblockanalytics.com/$name"), "script", page))
            assertTrue(model.isAd(Uri.parse("$marker?id=1"), "script", page))
            assertTrue(model.verdict(Uri.parse(marker), "ping", page, "POST").blocked)
            assertTrue(model.isAd(Uri.parse("https://other.adblockanalytics.com/event"), "xhr", page))
            assertTrue(model.isAd(Uri.parse("https://www.adblockanalytics.com/report"), "image", page))
            assertEquals(4, blocker.calls)
        } finally { model.clear() }
    }

    @Test fun aNewRequestIsMatchedOnceAndARepeatedOneNotAtAllRedirectIncluded() {
        val model = AdBlocker(autoLoad = false)
        val noop = AdVerdict.redirect("data:application/javascript;base64,KGZ1bmN0aW9uKCl7fSkoKQ==")
        val blocker = VerdictBlocker(mapOf("cdn.test" to noop, "ads.test" to AdVerdict.BLOCK,
            "www.adblockanalytics.com" to AdVerdict.BLOCK))
        val page = Uri.parse("https://page.test")
        try {
            install(model, blocker)
            val redirected = Uri.parse("https://cdn.test/ads/loader.js")
            assertSame(noop, model.verdict(redirected, "script", page))
            assertEquals(1, blocker.matches)
            repeat(50) { assertSame(noop, model.verdict(redirected, "script", page)) }
            assertTrue(model.isAd(redirected, "script", page))
            assertEquals("redirects come from the cache too", 1, blocker.matches)
            // Files a detector names like ads: blocking them is what gives the browser away.
            assertSame(AdVerdict.ALLOW, model.verdict(Uri.parse("https://www.adblockanalytics.com/google-adsense.js"), "script", page))
            assertSame(AdVerdict.BLOCK, model.verdict(Uri.parse("https://ads.test/b.js"), "script", page))
            assertSame(AdVerdict.ALLOW, model.verdict(Uri.parse("https://page.test/app.js"), "script", page))
            repeat(10) {
                model.verdict(Uri.parse("https://ads.test/b.js"), "script", page)
                model.verdict(Uri.parse("https://page.test/app.js"), "script", page)
            }
            assertEquals(3, blocker.matches)
            // Type and page context are part of the key.
            model.verdict(redirected, "xhr", page)
            model.verdict(redirected, "script", Uri.parse("https://other.test"))
            assertEquals(5, blocker.matches)
            // So is the method: a HEAD probe is not answered with the cached GET verdict.
            model.verdict(redirected, "script", page, "HEAD")
            model.verdict(redirected, "script", page, "HEAD")
            assertEquals(6, blocker.matches)
            // New rules are a new generation: nothing cached under the old ones is reused.
            val updated = VerdictBlocker(emptyMap())
            install(model, updated)
            assertSame(AdVerdict.ALLOW, model.verdict(redirected, "script", page))
            assertEquals(1, updated.matches)
        } finally { model.clear() }
    }

    @Test fun cacheIsBoundedAndOversizedUrlsAreNotRetained() {
        val model = AdBlocker(autoLoad = false)
        val blocker = Blocker()
        val page = Uri.parse("https://page.test")
        val first = Uri.parse("https://stream.test/0.m3u8?" + "x".repeat(1000))
        try {
            install(model, blocker)
            model.isAd(first, "xhr", page)
            repeat(400) { model.isAd(Uri.parse("https://stream.test/${it + 1}.m3u8?" + "x".repeat(1000)), "xhr", page) }
            val before = blocker.calls
            model.isAd(first, "xhr", page)
            assertEquals(before + 1, blocker.calls)
            val huge = Uri.parse("https://stream.test/live.m3u8?" + "x".repeat(3000))
            repeat(2) { model.isAd(huge, "xhr", page) }
            assertEquals(before + 3, blocker.calls)
        } finally { model.clear() }
    }
    @Test fun matcherFailuresAreNotCachedAsAllowedDecisions() {
        val model = AdBlocker(autoLoad = false)
        val blocker = Blocker(true).apply { fail = true }
        val url = Uri.parse("https://stream.test/live.m3u8")
        val page = Uri.parse("https://page.test")
        try {
            install(model, blocker)
            assertFalse(model.isAd(url, "xhr", page))
            blocker.fail = false
            assertTrue(model.isAd(url, "xhr", page))
            assertEquals(2, blocker.calls)
        } finally { model.clear() }
    }
    @Test fun replacingRulesDoesNotWaitForABusyNativeMatcher() {
        val model = AdBlocker(autoLoad = false)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val executor = java.util.concurrent.Executors.newFixedThreadPool(2)
        val blocker = object : ContentBlocker {
            override fun shouldBlock(url: Uri, type: String?, baseHost: String): Boolean {
                entered.countDown()
                release.await(5, java.util.concurrent.TimeUnit.SECONDS)
                return false
            }
            override fun serialize(file: File) = true
        }
        try {
            install(model, blocker)
            val request = executor.submit<Boolean> {
                model.isAd(Uri.parse("https://ads.test/banner"), "image", Uri.parse("https://page.test"))
            }
            assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS))
            executor.submit { install(model, Blocker(true)) }.get(1, java.util.concurrent.TimeUnit.SECONDS)
            assertTrue(model.isAd(Uri.parse("https://ads.test/banner"), "image", Uri.parse("https://page.test")))
            release.countDown()
            assertFalse(request.get(2, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            release.countDown()
            executor.shutdownNow()
            model.clear()
        }
    }

    /** Rules freed by a list update just as a request starts using them, as the native engine frees them. */
    private class ReplacedMidway(private val replace: () -> Unit) : ContentBlocker {
        override var isReleased = false
            private set
        override fun release() { isReleased = true }
        private fun <T> freed(empty: T): T { replace(); check(isReleased); return empty }
        override fun shouldBlock(url: Uri, type: String?, baseHost: String) = freed(false)
        override fun pageFilters(pageUrl: String) = freed("")
        override fun hiddenSelectors(pageUrl: String, classes: String, ids: String) = freed("[]")
        override fun serialize(file: File) = true
    }

    @Test fun aRequestCaughtByAListUpdateIsAnsweredByTheNewRules() {
        val ad = Uri.parse("https://ads.test/banner")
        val page = Uri.parse("https://page.test")
        val updated = object : ContentBlocker {
            override fun shouldBlock(url: Uri, type: String?, baseHost: String) = true
            override fun pageFilters(pageUrl: String) = "filters"
            override fun hiddenSelectors(pageUrl: String, classes: String, ids: String) = "[\".ad\"]"
            override fun serialize(file: File) = true
        }
        fun <T> duringUpdate(query: (AdBlocker) -> T): T {
            val model = AdBlocker(autoLoad = false)
            return try {
                install(model, ReplacedMidway { install(model, updated) })
                query(model)
            } finally { model.clear() }
        }
        assertTrue("request", duringUpdate { it.isAd(ad, "image", page) })
        assertTrue("new window", duringUpdate { it.isPopupAd(ad, page) })
        assertEquals("filters", duringUpdate { it.pageFilters("https://page.test/") })
        assertEquals("[\".ad\"]", duringUpdate { it.hiddenSelectors("https://page.test/", "ad", "") })
    }

    @Test fun rulesFreedWithoutAReplacementAnswerOnce() {
        val model = AdBlocker(autoLoad = false)
        install(model, ReplacedMidway { model.clear() })
        assertFalse(model.isAd(Uri.parse("https://ads.test/banner"), "image", Uri.parse("https://page.test")))
    }

    /** The real engine under real updates: no advertisement may pass while the rules change. */
    @Test fun noAdPassesWhileTheNativeRulesAreReplaced() {
        val native = RustAdBlockEngine { "[]" }
        val model = AdBlocker(autoLoad = false)
        val page = Uri.parse("https://page.test")
        val passed = java.util.concurrent.atomic.AtomicInteger()
        val stop = java.util.concurrent.atomic.AtomicBoolean()
        install(model, requireNotNull(native.compile("||ads.test^")))
        val requests = List(4) { thread ->
            kotlin.concurrent.thread {
                var n = 0
                // A new address each time, so the decision cache never answers.
                while (!stop.get()) if (!model.isAd(Uri.parse("https://ads.test/$thread/${n++}"), "image", page)) passed.incrementAndGet()
            }
        }
        try {
            repeat(3000) { install(model, requireNotNull(native.compile("||ads.test^"))) }
        } finally {
            stop.set(true)
            requests.forEach { it.join() }
            model.clear()
        }
        assertEquals(0, passed.get())
    }
}
