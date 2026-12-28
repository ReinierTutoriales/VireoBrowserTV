package com.reiniertutoriales.vireobrowsertv.activity.main

import android.app.Application
import android.os.Looper
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ConnectionWarmupTest {
    private val scope = MainScope()
    private val connected = mutableListOf<String>()
    private var allowed = true
    private val warmup = ConnectionWarmup({ scope }, { allowed }, connected::add)

    @After fun stop() = scope.cancel()

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun onlyTheAddressThatKeepsTheFocusIsConnected() {
        warmup.onFocus("https://one.test/")
        pass(100)
        warmup.onFocus("https://two.test/page?q=secret#part")
        pass(ConnectionWarmup.DWELL_MS + 50)
        assertEquals(listOf("https://two.test/"), connected)
    }

    @Test fun leavingTheAddressBeforeTheDwellConnectsToNothing() {
        warmup.onFocus("https://one.test/")
        pass(100)
        warmup.onFocus(null)
        pass(1_000)
        assertEquals(emptyList<String>(), connected)
    }

    @Test fun privateModeNeverConnectsAhead() {
        allowed = false
        warmup.onFocus("https://one.test/")
        pass(1_000)
        assertEquals(emptyList<String>(), connected)
    }

    @Test fun privateModeStartedDuringTheWaitStopsTheConnection() {
        warmup.onFocus("https://one.test/")
        pass(100)
        allowed = false
        pass(1_000)
        assertEquals(emptyList<String>(), connected)
    }

    @Test fun leavingPrivateModeDoesNotReusePrivateFocus() {
        allowed = false
        warmup.onFocus("https://one.test/")
        allowed = true
        pass(1_000)
        assertEquals(emptyList<String>(), connected)
    }

    @Test fun skipLocalNamesAndLiteralAddressesWithoutResolvingThem() {
        for (host in listOf("localhost", "a.localhost", "nas", "nas.LOCAL.", "nas.home.arpa",
            "127.0.0.1", "127.1", "2130706433", "[::1]", "router.lan", "site.test:65536")) {
            assertNull(host, ConnectionWarmup.originOf("https://$host/"))
        }
    }

    @Test fun onlyPublicWebOriginsAreUsed() {
        assertEquals("http://one.test:8080/", ConnectionWarmup.originOf("http://user:pass@one.test:8080/a"))
        assertEquals("https://duckduckgo.com/", ConnectionWarmup.originOf("https://duckduckgo.com/?q=[query]"))
        for (url in listOf("", "about:home", "file:///sdcard/a.html", "javascript:alert(1)", "https://", "http://192.168.1.1/", "http://nas.local/"))
            assertNull(url, ConnectionWarmup.originOf(url))
    }
}
