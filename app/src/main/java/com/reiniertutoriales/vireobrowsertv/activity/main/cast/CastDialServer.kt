package com.reiniertutoriales.vireobrowsertv.activity.main.cast

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import java.io.OutputStream
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Local DIAL (SSDP + HTTP) responder that advertises VireoBrowserTV as a YouTube / YouTube Music
 * Cast target on the LAN while the app is open in the foreground.
 */
internal class CastDialServer(
    context: Context,
    scope: CoroutineScope,
    deviceUuid: String,
    private val friendlyName: String = "VireoBrowserTV",
    hostInterfaceProvider: () -> LanServer.LocalInterface? = LanServer::findLocalInterface,
    background: Executor = Dispatchers.IO.asExecutor(),
    openSocket: (NetworkInterface) -> MulticastSocket = { LanServer.openSsdpSocket(it) },
    /** Returns whether the launch succeeded (pairing code registered on the theme's session). */
    private val onDialLaunch: (DialLaunchRequest) -> Boolean,
) : LanServer(context, scope, deviceUuid, TAG, "VireoBrowserTV-DIAL", hostInterfaceProvider, background, openSocket) {

    /** Launch data of a YouTube or YouTube Music phone: its pairing code and lounge theme ("cl" or "m"). */
    data class DialLaunchRequest(
        val pairingCode: String?,
        val theme: String?,
    )

    /** DIAL "run" id of the always-running YouTube app, as peer-dial reports it. */
    private val appPid = UUID.randomUUID().toString()

    override val descriptionPath get() = "/ssdp/device-desc.xml"
    override val announcedTargets = serviceTypes(deviceUuid)
    override val maxBodyBytes get() = 8 * 1024

    override fun searchReplies(target: String) = if (target in announcedTargets) listOf(target) else emptyList()

    override fun respond(request: HttpRequest, output: OutputStream) {
        val baseUrl = baseUrl() ?: return
        val path = request.path.replace(Regex("/{2,}"), "/").trimEnd('/').ifEmpty { "/" }
        val origin = request.headers["origin"]
        when {
            // A text/plain POST from any web page reaches us without a CORS preflight.
            request.method != "GET" && !isAllowedOrigin(origin) -> {
                Log.w(TAG, "DIAL ${request.method} refused for origin $origin")
                writeResponse(output, 403, "Forbidden", "text/plain", "")
            }
            request.method == "GET" && path == descriptionPath -> {
                writeResponse(
                    output = output,
                    status = 200,
                    reason = "OK",
                    contentType = "application/xml",
                    body = deviceDescXml(deviceUuid, friendlyName, baseUrl),
                    extraHeaders = mapOf("Application-URL" to "$baseUrl/apps"),
                )
            }
            request.method == "GET" && path == "/apps" -> writeResponse(output, 204, "No Content", "text/plain", "")
            request.method == "GET" && path == "/apps/YouTube" -> {
                writeResponse(output, 200, "OK", "application/xml", youtubeAppXml(appPid))
            }
            request.method == "POST" && path == "/apps/YouTube" -> {
                // The app is always running, so peer-dial answers 200, with LOCATION when it launched.
                val params = parseFormUrlEncoded(request.query) + parseFormUrlEncoded(request.body)
                val launch = DialLaunchRequest(
                    pairingCode = params["pairingCode"]?.takeIf { it.isNotBlank() },
                    theme = params["theme"]?.takeIf { it.isNotBlank() },
                )
                Log.i(TAG, "DIAL launch theme=${launch.theme} pairing=${launch.pairingCode != null}")
                val launched = onDialLaunch(launch)
                writeResponse(
                    output = output,
                    status = 200,
                    reason = "OK",
                    contentType = "text/plain",
                    body = "",
                    extraHeaders = if (launched) mapOf("LOCATION" to "$baseUrl/apps/YouTube/$appPid") else emptyMap(),
                )
            }
            request.method == "DELETE" && path.startsWith("/apps/YouTube/") ->
                writeResponse(output, 405, "Method Not Allowed", "text/plain", "")
            else -> writeResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not found")
        }
    }

    internal companion object {
        private const val TAG = "CastDialServer"
        private const val DIAL_SERVICE_TYPE = "urn:dial-multiscreen-org:service:dial:1"
        private const val DIAL_DEVICE_TYPE = "urn:dial-multiscreen-org:device:dial:1"

        /**
         * Who may launch or stop the app: native apps send no Origin or a
         * "package:" one; of web pages, only YouTube's own. Anything else is a page trying to cast
         * from the browser of someone on the network.
         */
        internal fun isAllowedOrigin(origin: String?): Boolean {
            if (origin.isNullOrBlank()) return true
            if (origin.startsWith("package:")) return true
            val uri = runCatching { java.net.URI(origin) }.getOrNull() ?: return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            return uri.scheme.equals("https", ignoreCase = true) &&
                (host == "youtube.com" || host.endsWith(".youtube.com"))
        }

        /** Search targets peer-dial answers and announces. */
        internal fun serviceTypes(uuid: String) =
            listOf(DIAL_SERVICE_TYPE, DIAL_DEVICE_TYPE, "upnp:rootdevice", SSDP_ALL, "uuid:$uuid")

        internal fun deviceDescXml(uuid: String, friendlyName: String, baseUrl: String): String {
            val safeName = xmlEscape(friendlyName)
            return """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <specVersion>
    <major>1</major>
    <minor>0</minor>
  </specVersion>
  <URLBase>${xmlEscape(baseUrl)}</URLBase>
  <device>
    <deviceType>urn:dial-multiscreen-org:device:dial:1</deviceType>
    <friendlyName>$safeName</friendlyName>
    <manufacturer>VireoBrowserTV</manufacturer>
    <modelName>Android TV</modelName>
    <UDN>uuid:${xmlEscape(uuid)}</UDN>
    <serviceList>
      <service>
        <serviceType>urn:dial-multiscreen-org:service:dial:1</serviceType>
        <serviceId>urn:dial-multiscreen-org:serviceId:dial</serviceId>
        <controlURL>/ssdp/notfound</controlURL>
        <eventSubURL>/ssdp/notfound</eventSubURL>
        <SCPDURL>/ssdp/notfound</SCPDURL>
      </service>
    </serviceList>
  </device>
</root>"""
        }

        /**
         * Running, no stop, and no screenId in additionalData, as peer-dial serves it for
         * yt-cast-receiver: the phone then POSTs a launch with its pairing code and theme.
         */
        internal fun youtubeAppXml(pid: String): String =
            """<?xml version="1.0" encoding="UTF-8"?>
<service xmlns="urn:dial-multiscreen-org:schemas:dial" dialVer="1.7">
  <name>YouTube</name>
  <options allowStop="false"/>
  <state>running</state>
  <link rel="run" href="${xmlEscape(pid)}"/>
</service>"""

        internal fun parseFormUrlEncoded(encoded: String): Map<String, String> {
            if (encoded.isEmpty()) return emptyMap()
            val out = HashMap<String, String>()
            for (pair in encoded.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrNull() ?: continue
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull() ?: continue
                out[k] = v
            }
            return out
        }
    }
}
