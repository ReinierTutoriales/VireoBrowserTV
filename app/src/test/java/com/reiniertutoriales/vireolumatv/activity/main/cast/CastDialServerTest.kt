package com.reiniertutoriales.vireolumatv.activity.main.cast

import androidx.test.core.app.ApplicationProvider
import com.reiniertutoriales.vireolumatv.VireoLumaTVApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoLumaTVApp::class)
class CastDialServerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun ssdpSearchTargetExtractionAndResponseFormatting() {
        val search = "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: urn:dial-multiscreen-org:service:dial:1\r\n\r\n"
        assertEquals("urn:dial-multiscreen-org:service:dial:1", CastDialServer.extractSearchTarget(search))
        assertNull(CastDialServer.extractSearchTarget("NOTIFY * HTTP/1.1\r\nST: ssdp:all\r\n\r\n"))

        val reply = CastDialServer.buildSsdpResponse(
            st = "urn:dial-multiscreen-org:service:dial:1",
            location = "http://192.168.1.20:12345/ssdp/device-desc.xml",
            usn = "uuid:test-uuid::urn:dial-multiscreen-org:service:dial:1",
        )
        assertTrue(reply.contains("LOCATION: http://192.168.1.20:12345/ssdp/device-desc.xml"))
        assertTrue(reply.contains("ST: urn:dial-multiscreen-org:service:dial:1"))
    }

    @Test
    fun onlyPhoneAppsAndYouTubeMayLaunch() {
        assertTrue(CastDialServer.isAllowedOrigin(null))
        assertTrue(CastDialServer.isAllowedOrigin("package:com.google.ios.youtubemusic"))
        assertTrue(CastDialServer.isAllowedOrigin("https://www.youtube.com"))
        assertTrue(CastDialServer.isAllowedOrigin("https://music.youtube.com"))
        assertFalse(CastDialServer.isAllowedOrigin("https://evil.example"))
        assertFalse(CastDialServer.isAllowedOrigin("https://youtube.com.evil.example"))
        assertFalse(CastDialServer.isAllowedOrigin("http://www.youtube.com"))
        assertFalse(CastDialServer.isAllowedOrigin("null"))
    }

    @Test
    fun onlyAddressHostsReachTheCastServers() {
        assertTrue(CastDialServer.isAddressHost(null))
        assertTrue(CastDialServer.isAddressHost("192.168.1.20:41234"))
        assertTrue(CastDialServer.isAddressHost("10.0.0.5"))
        assertTrue(CastDialServer.isAddressHost("[fe80::1]:41234"))
        assertFalse(CastDialServer.isAddressHost("rebind.example:41234"))
        assertFalse(CastDialServer.isAddressHost("localhost:41234"))
        assertFalse(CastDialServer.isAddressHost("192.168.1.20.rebind.example"))
        assertFalse(CastDialServer.isAddressHost("256.1.1.1"))
        assertFalse(CastDialServer.isAddressHost("[rebind.example]"))
        for (invalid in listOf("", "[::1", "[::1]extra", "127.0.0.1:bad", "127.0.0.1:65536",
            "127.0.0.1:80/path", "user@127.0.0.1")) {
            assertFalse(invalid, CastDialServer.isAddressHost(invalid))
        }
    }

    @Test
    fun ssdpAnswersTheSameSearchTargetsAsPeerDial() {
        val uuid = "11111111-2222-3333-4444-555555555555"
        assertEquals(
            listOf(
                "urn:dial-multiscreen-org:service:dial:1",
                "urn:dial-multiscreen-org:device:dial:1",
                "upnp:rootdevice",
                "ssdp:all",
                "uuid:$uuid",
            ),
            CastDialServer.serviceTypes(uuid),
        )
    }

    @Test
    fun dialServesARunningYouTubeAppAndForwardsLaunchThemeAndPairingCode() {
        val loopbackIf = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        val launches = mutableListOf<CastDialServer.DialLaunchRequest>()
        val server = CastDialServer(
            context = ApplicationProvider.getApplicationContext(),
            scope = scope,
            deviceUuid = "11111111-2222-3333-4444-555555555555",
            hostInterfaceProvider = { CastDialServer.LocalInterface("127.0.0.1", loopbackIf) },
            onDialLaunch = { launches.add(it); it.theme == "m" },
        )
        try {
            assertTrue(server.start())
            val port = server.httpPort
            assertNotNull(port)
            val base = "http://127.0.0.1:$port"

            val desc = request("GET", "$base/ssdp/device-desc.xml")
            assertEquals(200, desc.code)
            // No trailing slash: the phone adds "/YouTube" itself.
            assertEquals("$base/apps", desc.headers["Application-URL"])
            assertTrue(desc.body.contains("<friendlyName>VireoLumaTV</friendlyName>"))
            assertTrue(desc.body.contains("<URLBase>$base</URLBase>"))

            val appState = request("GET", "$base/apps/YouTube")
            assertEquals(200, appState.code)
            assertTrue(appState.body.contains("<state>running</state>"))
            assertTrue(appState.body.contains("<options allowStop=\"false\"/>"))
            assertTrue(appState.body.contains("<link rel=\"run\" href=\""))
            // Without a screenId the phone must POST a launch that says which app is casting.
            assertFalse(appState.body.contains("screenId"))
            assertEquals(200, request("GET", "$base/apps//YouTube").code)

            val music = request("POST", "$base/apps/YouTube", "pairingCode=pair-1&theme=m&v=abc")
            assertEquals(200, music.code)
            assertTrue(music.headers["LOCATION"].orEmpty().startsWith("$base/apps/YouTube/"))
            assertEquals(CastDialServer.DialLaunchRequest("pair-1", "m"), launches[0])

            val youtube = request("POST", "$base/apps/YouTube?pairingCode=pair-2&theme=cl", "")
            assertEquals(200, youtube.code)
            assertNull(youtube.headers["LOCATION"])
            assertEquals(CastDialServer.DialLaunchRequest("pair-2", "cl"), launches[1])

            assertEquals(405, request("DELETE", "$base/apps/YouTube/run").code)
            // A web page on the network cannot pair with the TV.
            assertEquals(403, rawPostStatus(port!!, "/apps/YouTube", "pairingCode=pair-3&theme=m", "https://evil.example"))
            // Nor one whose domain was rebound to the TV's address, even with an accepted Origin.
            assertEquals(
                403,
                rawPostStatus(port, "/apps/YouTube", "pairingCode=pair-4&theme=m", "https://www.youtube.com", "rebind.example:$port"),
            )
            assertEquals(2, launches.size)
            assertEquals(204, request("GET", "$base/apps").code)
        } finally {
            server.close()
        }
    }

    @Test
    fun closeSendsByeByeAwayFromTheCallingThread() {
        val loopbackIf = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        val uuid = "99999999-2222-3333-4444-555555555555"
        val group = InetAddress.getByName("239.255.255.250")
        val background = ArrayList<Runnable>()
        MulticastSocket(null).use { listener ->
            listener.reuseAddress = true
            listener.bind(InetSocketAddress(1900))
            listener.networkInterface = loopbackIf
            listener.joinGroup(InetSocketAddress(group, 1900), loopbackIf)
            listener.soTimeout = 300
            val server = CastDialServer(
                context = ApplicationProvider.getApplicationContext(),
                scope = scope,
                deviceUuid = uuid,
                hostInterfaceProvider = { CastDialServer.LocalInterface("127.0.0.1", loopbackIf) },
                background = { background += it },
                onDialLaunch = { false },
            )
            try {
                assertTrue(server.start())
                assertTrue(listener.awaitNotify(uuid, "ssdp:alive", 5_000))
            } finally {
                server.close()
            }
            // onStop runs this on the main thread, where Android throws NetworkOnMainThreadException.
            assertFalse(listener.awaitNotify(uuid, "ssdp:byebye", 300))
            assertEquals(1, background.size)
            background.single().run()
            assertTrue(listener.awaitNotify(uuid, "ssdp:byebye", 2_000))
        }
    }

    @Test
    fun stoppingDoesNotWaitForAnOutstandingAliveSend() {
        val loopback = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        val sending = CountDownLatch(1)
        val allowSend = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val socket = object : MulticastSocket(null) {
            override fun send(packet: DatagramPacket) {
                sending.countDown()
                allowSend.await(5, TimeUnit.SECONDS)
            }
        }
        val server = CastDialServer(
            context = ApplicationProvider.getApplicationContext(),
            scope = scope,
            deviceUuid = "test",
            hostInterfaceProvider = { CastDialServer.LocalInterface("127.0.0.1", loopback) },
            openSocket = { socket },
            onDialLaunch = { false },
        )
        try {
            assertTrue(server.start())
            assertTrue(sending.await(5, TimeUnit.SECONDS))
            kotlin.concurrent.thread {
                server.close()
                stopped.countDown()
            }
            assertTrue("close waited for the network", stopped.await(2, TimeUnit.SECONDS))
        } finally {
            allowSend.countDown()
            server.close()
            socket.close()
        }
    }

    @Test
    fun failedSsdpBindClosesThePartiallyConfiguredSocket() {
        val loopback = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        MulticastSocket(0).use { bound ->
            // Binding a second time fails before the server can take ownership.
            val result = runCatching { CastDialServer.openSsdpSocket(loopback, bound) }
            assertTrue(result.isFailure)
            assertTrue(bound.isClosed)
        }
    }

    @Test
    fun aServerClosedWhileItsSsdpSocketOpensLeavesNoSocketOpen() {
        val loopbackIf = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        val background = ArrayList<Runnable>()
        val server = CastDialServer(
            context = ApplicationProvider.getApplicationContext(),
            scope = scope,
            deviceUuid = "88888888-2222-3333-4444-555555555555",
            hostInterfaceProvider = { CastDialServer.LocalInterface("127.0.0.1", loopbackIf) },
            background = { synchronized(background) { background += it } },
            onDialLaunch = { false },
        )
        // onStart then onStop at once: the SSDP socket is still being opened on IO.
        assertTrue(server.start())
        server.close()
        val field = CastDialServer::class.java.getDeclaredField("ssdpSocket").apply { isAccessible = true }
        val deadline = System.nanoTime() + 2_000_000_000L
        while (System.nanoTime() < deadline) {
            val socket = field.get(server) as MulticastSocket?
            // Before the fix the loop stored its socket after close() and nothing ever closed it.
            assertTrue("The closed server keeps an open SSDP socket", socket == null || socket.isClosed)
            Thread.sleep(50)
        }
        synchronized(background) { background.forEach(Runnable::run) }
    }

    private fun MulticastSocket.awaitNotify(uuid: String, nts: String, timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        val buf = ByteArray(2048)
        while (System.nanoTime() < deadline) {
            val packet = DatagramPacket(buf, buf.size)
            try {
                receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            }
            val text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
            if (text.startsWith("NOTIFY") && "NTS: $nts" in text && uuid in text) return true
        }
        return false
    }

    private data class HttpResult(val code: Int, val body: String, val headers: Map<String, String>)

    /** HttpURLConnection will not send Origin, so a web page's POST is written by hand. */
    private fun rawPostStatus(port: Int, path: String, body: String, origin: String, host: String = "127.0.0.1:$port"): Int {
        java.net.Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 2000
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            val head = "POST $path HTTP/1.1\r\nHost: $host\r\nOrigin: $origin\r\n" +
                "Content-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            socket.getOutputStream().apply { write(head.toByteArray(StandardCharsets.UTF_8)); write(bytes); flush() }
            val status = socket.getInputStream().bufferedReader(StandardCharsets.UTF_8).readLine().orEmpty()
            return status.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
        }
    }

    private fun request(method: String, targetUrl: String, formBody: String? = null): HttpResult {
        val conn = URI.create(targetUrl).toURL().openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 2000
        conn.readTimeout = 2000
        if (formBody != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { it.write(formBody) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..399) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
        val headers = conn.headerFields.mapNotNull { (k, v) ->
            if (k != null && v.isNotEmpty()) k to v.first() else null
        }.toMap()
        conn.disconnect()
        return HttpResult(code, text, headers)
    }
}
