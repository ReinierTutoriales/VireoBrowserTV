package com.reiniertutoriales.vireobrowsertv.activity.main.cast

import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The stored screen is what paired phones know the TV by. */
@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class)
class LoungeSessionTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = object : LoungeSession.ScreenStore {
        @Volatile override var screenId = "paired"
    }

    @After fun release() = scope.cancel()

    /** Runs a session against a server that answers the token request; ends at the second one. */
    private fun connect(status: Int, body: String) {
        val tokens = CountDownLatch(2)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun answer(path: String, code: Int, text: String, seen: () -> Unit = {}) = server.createContext(path) { exchange ->
            exchange.requestBody.readBytes()
            exchange.sendResponseHeaders(code, text.length.toLong())
            exchange.responseBody.use { it.write(text.toByteArray()) }
            seen()
        }
        answer("/pairing/get_lounge_token_batch", status, body) { tokens.countDown() }
        answer("/pairing/generate_screen_id", 200, "fresh")
        server.start()
        val session = LoungeSession("cl", store, "device", "TV", scope, { _, _, _ -> }, Dispatchers.Unconfined,
            "http://127.0.0.1:${server.address.port}")
        try {
            session.start()
            assertTrue(tokens.await(10, TimeUnit.SECONDS))
        } finally {
            session.close()
            server.stop(0)
        }
    }

    @Test fun aServerFailureKeepsTheScreenPhonesArePairedWith() {
        connect(503, "busy")
        assertEquals("paired", store.screenId)
    }

    @Test fun aScreenTheServerNoLongerKnowsIsReplaced() {
        connect(200, """{"screens":[]}""")
        assertEquals("fresh", store.screenId)
    }
}
