package com.reiniertutoriales.vireobrowsertv.adblock

import android.net.Uri
import java.util.Locale

/** WebView exposes request headers, not the response MIME type. Prefer destination over Accept. */
internal object AdblockRequestClassifier {
    /**
     * The document a request belongs to. Filter options such as `domain=` and `third-party` refer to
     * the frame that made it, not to the tab: WebView names that frame in the Referer or, when the
     * page hides it (`no-referrer`), in the Origin. Without either the tab's page is used.
     */
    fun pageContext(url: Uri, currentPage: Uri, mainFrame: Boolean, headers: Map<String, String>): Uri =
        if (mainFrame) url else requester(headers) ?: currentPage

    /**
     * A service worker's request belongs to no tab: its site is the web Referer or Origin (the
     * worker or the page that started the fetch). Without either the site is unknown (null);
     * guessing would decide first- or third-party rules wrongly.
     */
    fun serviceWorkerContext(headers: Map<String, String>): Uri? = requester(headers)

    private fun requester(headers: Map<String, String>): Uri? = webAddress(headers, "Referer") ?: webAddress(headers, "Origin")

    private fun webAddress(headers: Map<String, String>, name: String): Uri? =
        headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.let(Uri::parse)
            ?.takeIf { (it.scheme == "https" || it.scheme == "http") && !it.host.isNullOrEmpty() }

    private fun Uri.webPort() = if (port != -1) port else if (scheme == "https") 443 else 80

    private fun sameOrigin(a: Uri, b: Uri) =
        a.scheme == b.scheme && a.host.equals(b.host, true) && a.webPort() == b.webPort()

    private fun extensionType(url: Uri): String? =
        when (url.lastPathSegment?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)) {
            "js", "mjs" -> "script"
            "css" -> "style"
            "png", "jpg", "jpeg", "webp", "svg", "gif", "bmp", "tiff", "ico", "avif" -> "image"
            "woff", "woff2", "ttf", "otf", "eot" -> "font"
            "mp4", "mov", "avi", "webm", "mp3", "m4a", "ogg", "wav", "m3u8", "mpd" -> "media"
            else -> null
        }

    fun hasImageName(url: Uri): Boolean = extensionType(url) == "image"

    /**
     * Type of a request that accepts anything. WebView does not pass on Sec-Fetch-Dest, but the
     * Fetch standard leaves enough: images and styles always say what they accept, only scripts,
     * media and fetch()/XHR do not, and a fetch of another origin carries Origin unless it is no-cors.
     */
    private fun typeOfAcceptAll(url: Uri, method: String, origin: String?, range: String?, page: Uri?): String {
        if (!method.equals("GET", true) && !method.equals("HEAD", true)) return "xhr"
        val named = extensionType(url)
        if (named == "script" || named == "font" || named == "media") return named
        if (!origin.isNullOrBlank()) return "xhr"
        if (!range.isNullOrBlank()) return "media"
        return if (page == null) named ?: "unknown" else if (sameOrigin(url, page)) "xhr" else "script"
    }

    private fun String.matchesMimeAt(start: Int, mime: String): Boolean {
        var index = start
        while (index < length && this[index].isWhitespace()) index++
        if (!regionMatches(index, mime, 0, mime.length, ignoreCase = true)) return false
        index += mime.length
        while (index < length && this[index].isWhitespace()) index++
        return index == length || this[index] == ';' || this[index] == ','
    }

    fun classify(url: Uri, headers: Map<String, String>, mainFrame: Boolean, method: String = "GET"): String {
        if (mainFrame) return "document"
        fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
        // Explicit destination takes precedence; avoid parsing Accept on the common path.
        val destination = header("Sec-Fetch-Dest")
        // An HTML hyperlink audit is a POST with Ping-To and text/ping. A generic
        // empty destination alone also covers fetch and XHR, so it cannot identify a ping.
        if (method.equals("POST", true) && (destination.isNullOrBlank() || destination.equals("empty", true)) &&
            header("Content-Type")?.substringBefore(';')?.trim().equals("text/ping", true) &&
            !header("Ping-To").isNullOrBlank()
        ) return "ping"
        when (destination?.lowercase(Locale.ROOT)) {
            "document", "iframe", "frame" -> return "subdocument"
            "script", "worker", "sharedworker", "serviceworker" -> return "script"
            "style" -> return "style"
            "image" -> return "image"
            "font" -> return "font"
            "audio", "video", "track" -> return "media"
            "object", "embed" -> return "object"
            "empty" -> return "xhr"
        }
        // Navigation Accept overrides misleading URL extensions without token allocation.
        val acceptHeader = header("Accept")
        if (destination.isNullOrBlank() && acceptHeader != null && acceptHeader.matchesMimeAt(0, "text/html")) {
            val comma = acceptHeader.indexOf(',')
            if (comma >= 0 && acceptHeader.matchesMimeAt(comma + 1, "application/xhtml+xml")) {
                return "subdocument"
            }
        }
        if (header("X-Requested-With").equals("XMLHttpRequest", true)) return "xhr"
        if (acceptHeader?.trim() == "*/*")
            return typeOfAcceptAll(url, method, header("Origin"), header("Range"), webAddress(headers, "Referer"))
        // URL extensions are cheaper to inspect than splitting and normalizing Accept.
        extensionType(url)?.let { return it }
        // Accept can mix HTML, images and wildcards; parse only on ambiguous requests.
        if (acceptHeader == null) return "unknown"
        var result: String? = null
        for (entry in acceptHeader.splitToSequence(',')) {
            val mime = entry.substringBefore(';').trim().lowercase(Locale.ROOT)
            if (mime == "*/*") continue
            val type = when {
                mime == "application/json" || mime.endsWith("+json") -> "xhr"
                mime.startsWith("image/") -> "image"
                mime == "text/css" -> "style"
                mime == "application/javascript" || mime == "text/javascript" -> "script"
                mime.startsWith("audio/") || mime.startsWith("video/") -> "media"
                mime == "text/html" || mime == "application/xhtml+xml" -> "subdocument"
                else -> return "unknown"
            }
            if (result != null && result != type) return "unknown"
            result = type
        }
        return result ?: "unknown"
    }
}
