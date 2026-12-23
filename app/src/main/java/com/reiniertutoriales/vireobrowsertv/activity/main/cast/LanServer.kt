package com.reiniertutoriales.vireobrowsertv.activity.main.cast

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executor

/**
 * Small HTTP server announced over SSDP on the local network while the app is in the foreground.
 * DIAL ([CastDialServer]) and DLNA ([DlnaMediaRendererServer]) add their targets and requests.
 */
internal abstract class LanServer(
    private val context: Context,
    protected val scope: CoroutineScope,
    protected val deviceUuid: String,
    private val tag: String,
    private val lockName: String,
    private val hostInterfaceProvider: () -> LocalInterface?,
    private val background: Executor,
    private val openSocket: (NetworkInterface) -> MulticastSocket,
) : Closeable {

    data class LocalInterface(
        val hostAddress: String,
        val networkInterface: NetworkInterface,
    )

    /** Header names are lowercase. */
    protected class HttpRequest(
        val method: String,
        val path: String,
        val query: String,
        val headers: Map<String, String>,
        val body: String,
    )

    /** Path of the device description that SSDP points to. */
    protected abstract val descriptionPath: String
    /** Targets announced when the server starts and withdrawn when it closes. */
    protected abstract val announcedTargets: List<String>
    protected abstract val maxBodyBytes: Int
    /** Header lines, each ending in CRLF, that every response carries. */
    protected open val commonHeaders: String get() = ""

    /** Targets to answer for a search, empty to ignore it. */
    protected abstract fun searchReplies(target: String): List<String>
    protected open fun usn(target: String): String = "uuid:$deviceUuid::$target"
    /** Answers a request already checked against DNS rebinding. */
    protected abstract fun respond(request: HttpRequest, output: OutputStream)

    private val serverDispatcher = Dispatchers.IO.limitedParallelism(4)
    private var serverSocket: ServerSocket? = null
    /** Guards [ssdpSocket]: the SSDP loop opens it on IO while close() may already run. */
    private val ssdpLock = Any()
    // Only IO workers wait for announcements. onStop must never wait for a network send.
    private val announcementLock = Any()
    private var ssdpSocket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var httpJob: Job? = null
    private var ssdpJob: Job? = null
    private var activeHost: String? = null
    @Volatile protected var closed = false
        private set

    val httpPort: Int?
        get() = serverSocket?.localPort

    fun start(): Boolean {
        if (closed) return false
        if (serverSocket != null) return true
        val localIf = hostInterfaceProvider() ?: return false
        val http = try {
            ServerSocket(0)
        } catch (error: Exception) {
            Log.w(tag, "Could not bind the HTTP socket", error)
            return false
        }
        serverSocket = http
        activeHost = localIf.hostAddress

        acquireMulticastLock()
        startHttpAcceptLoop(http)
        startSsdpLoop(localIf)
        return true
    }

    override fun close() {
        if (closed) return
        closed = true
        httpJob?.cancel()
        httpJob = null
        ssdpJob?.cancel()
        ssdpJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        synchronized(ssdpLock) { ssdpSocket.also { ssdpSocket = null } }?.let { socket ->
            // onStop closes this on the main thread, where Android refuses the send.
            background.execute {
                synchronized(announcementLock) { socket.use { announce(it, "ssdp:byebye", "") } }
            }
        }
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock(lockName)?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun startHttpAcceptLoop(http: ServerSocket) {
        httpJob = scope.launch(serverDispatcher) {
            while (isActive && !closed && !http.isClosed) {
                val client = try {
                    http.accept()
                } catch (_: Exception) {
                    break
                }
                launch(serverDispatcher) {
                    withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                        handleHttpClient(client)
                    } ?: runCatching { client.close() }
                }
            }
        }
    }

    protected fun baseUrl(): String? = httpPort?.let { "http://$activeHost:$it" }

    private fun descriptionUrl(): String? = baseUrl()?.plus(descriptionPath)

    private fun startSsdpLoop(localIf: LocalInterface) {
        ssdpJob = scope.launch(serverDispatcher) {
            val socket = try {
                openSocket(localIf.networkInterface)
            } catch (error: Exception) {
                Log.w(tag, "Could not join SSDP multicast", error)
                return@launch
            }
            val owned = synchronized(ssdpLock) {
                if (closed) return@synchronized false
                ssdpSocket = socket
                true
            }
            if (!owned) {
                socket.close()
                return@launch
            }
            synchronized(announcementLock) {
                val location = descriptionUrl()
                if (!closed && location != null) announce(socket, "ssdp:alive", location)
            }
            val buf = ByteArray(2048)
            while (isActive && !closed && !socket.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: Exception) {
                    break
                }
                val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                val searched = extractSearchTarget(text) ?: continue
                val location = descriptionUrl() ?: continue
                for (target in searchReplies(searched)) {
                    val bytes = buildSsdpResponse(target, location, usn(target)).toByteArray(Charsets.UTF_8)
                    runCatching { socket.send(DatagramPacket(bytes, bytes.size, packet.address, packet.port)) }
                }
            }
        }
    }

    private fun announce(socket: MulticastSocket, nts: String, location: String) {
        val group = runCatching { InetAddress.getByName(SSDP_ADDRESS) }.getOrNull() ?: return
        for (target in announcedTargets) {
            val bytes = buildSsdpNotify(target, usn(target), location, nts).toByteArray(Charsets.UTF_8)
            runCatching { socket.send(DatagramPacket(bytes, bytes.size, group, SSDP_PORT)) }
        }
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = SOCKET_TIMEOUT_MS
                val request = readHttpRequest(client, client.getInputStream()) ?: return
                val host = request.headers["host"]
                if (isAddressHost(host)) {
                    respond(request, client.getOutputStream())
                } else {
                    Log.w(tag, "${request.method} refused for host $host")
                    writeResponse(client.getOutputStream(), 403, "Forbidden", "text/plain", "")
                }
            }.onFailure { error ->
                if (!closed) Log.d(tag, "Client request ended", error)
            }
        }
    }

    private fun readHttpRequest(socket: Socket, input: InputStream): HttpRequest? {
        val deadlineNs = System.nanoTime() + REQUEST_TIMEOUT_MS * 1_000_000L
        fun refreshTimeout(): Boolean {
            val remainingMs = (deadlineNs - System.nanoTime()) / 1_000_000L
            if (remainingMs <= 0L) return false
            socket.soTimeout = remainingMs.coerceAtMost(SOCKET_TIMEOUT_MS.toLong()).toInt()
            return true
        }
        val headerBytes = ByteArrayOutputStream()
        var state = 0
        while (headerBytes.size() < MAX_HEADER_BYTES) {
            if (!refreshTimeout()) return null
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> break
                b == '\r'.code -> 1
                else -> 0
            }
        }
        val headerText = headerBytes.toString(Charsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull()?.split(' ') ?: return null
        if (requestLine.size < 2) return null
        val method = requestLine[0].uppercase(Locale.ROOT)
        val target = requestLine[1]
        val qIndex = target.indexOf('?')
        val path = if (qIndex >= 0) target.substring(0, qIndex) else target
        val query = if (qIndex >= 0) target.substring(qIndex + 1) else ""

        val headers = HashMap<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            if (headers.put(name, line.substring(colon + 1).trim()) != null && name == "host") return null
        }
        val contentLength = headers["content-length"].let { if (it == null) 0 else it.toIntOrNull() ?: return null }
        if (contentLength !in 0..maxBodyBytes) return null
        val bodyBytes = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            if (!refreshTimeout()) return null
            val n = input.read(bodyBytes, readTotal, contentLength - readTotal)
            if (n < 0) return null
            readTotal += n
        }
        return HttpRequest(method, path, query, headers, String(bodyBytes, Charsets.UTF_8))
    }

    protected fun writeResponse(
        output: OutputStream,
        status: Int,
        reason: String,
        contentType: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val payload = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${payload.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append(commonHeaders)
            for ((k, v) in extraHeaders) append("$k: $v\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (payload.isNotEmpty()) output.write(payload)
        output.flush()
    }

    internal companion object {
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        internal const val SSDP_ALL = "ssdp:all"
        private const val SOCKET_TIMEOUT_MS = 5_000
        private const val REQUEST_TIMEOUT_MS = 10_000L
        private const val MAX_HEADER_BYTES = 8 * 1024

        /**
         * Phones reach these servers at the address that SSDP gave them, and HTTP/1.0 clients may
         * send no Host. A name means DNS rebinding: a web page whose domain now points at the TV.
         */
        internal fun isAddressHost(host: String?): Boolean {
            if (host == null) return true
            val uri = runCatching { java.net.URI("http://$host").parseServerAuthority() }.getOrNull()
                ?: return false
            if (uri.rawAuthority != host || uri.rawUserInfo != null || host.endsWith(':')) return false
            if (uri.port != -1 && uri.port !in 1..65535) return false
            val address = uri.host ?: return false
            if (address.startsWith('[')) return '%' !in address
            val parts = address.split('.')
            return parts.size == 4 && parts.all { octet ->
                octet.length in 1..3 && octet.all { it in '0'..'9' } && octet.toInt() <= 255
            }
        }

        internal fun openSsdpSocket(
            localInterface: NetworkInterface,
            socket: MulticastSocket = MulticastSocket(null),
        ): MulticastSocket {
            try {
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(SSDP_PORT))
                socket.networkInterface = localInterface
                socket.joinGroup(InetSocketAddress(InetAddress.getByName(SSDP_ADDRESS), SSDP_PORT), localInterface)
                return socket
            } catch (error: Exception) {
                socket.close()
                throw error
            }
        }

        internal fun findLocalInterface(): LocalInterface? {
            val candidates = ArrayList<LocalInterface>()
            val ifaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                val active = runCatching { iface.isUp && !iface.isLoopback && !iface.isVirtual }.getOrDefault(false)
                if (!active) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && addr.isSiteLocalAddress && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        candidates.add(LocalInterface(host, iface))
                    }
                }
            }
            return candidates.firstOrNull { it.hostAddress.startsWith("192.168.") || it.hostAddress.startsWith("10.") }
                ?: candidates.firstOrNull()
        }

        internal fun extractSearchTarget(packetText: String): String? {
            val lines = packetText.split("\r\n", "\n")
            val first = lines.firstOrNull()?.trim() ?: return null
            if (!first.startsWith("M-SEARCH ", ignoreCase = true)) return null
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0 && line.substring(0, colon).trim().equals("ST", ignoreCase = true)) {
                    return line.substring(colon + 1).trim()
                }
            }
            return null
        }

        internal fun buildSsdpResponse(st: String, location: String, usn: String): String =
            "HTTP/1.1 200 OK\r\n" +
                "CACHE-CONTROL: max-age=1800\r\n" +
                "DATE: ${httpDateNow()}\r\n" +
                "EXT:\r\n" +
                "LOCATION: $location\r\n" +
                "OPT: \"http://schemas.upnp.org/upnp/1/0/\"; ns=01\r\n" +
                "CONFIGID.UPNP.ORG: 7337\r\n" +
                "BOOTID.UPNP.ORG: 7337\r\n" +
                "SERVER: Linux/Android UPnP/1.0 VireoBrowserTV/1.0\r\n" +
                "ST: $st\r\n" +
                "USN: $usn\r\n\r\n"

        internal fun buildSsdpNotify(nt: String, usn: String, location: String, nts: String): String =
            buildString {
                append("NOTIFY * HTTP/1.1\r\n")
                append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
                append("CACHE-CONTROL: max-age=1800\r\n")
                if (location.isNotEmpty()) append("LOCATION: $location\r\n")
                append("NT: $nt\r\n")
                append("NTS: $nts\r\n")
                append("SERVER: Linux/Android UPnP/1.0 VireoBrowserTV/1.0\r\n")
                append("USN: $usn\r\n\r\n")
            }

        private fun httpDateNow(): String =
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }.format(Date())

        internal fun xmlEscape(text: String): String = buildString(text.length) {
            for (ch in text) when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
