package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.WebResourceResponse
import com.reiniertutoriales.vireobrowsertv.adblock.AdVerdict
import com.reiniertutoriales.vireobrowsertv.adblock.AdblockRequestClassifier
import com.reiniertutoriales.vireobrowsertv.adblock.AdblockSurrogates
import java.io.InputStream

/** Answers for blocked requests, shared by page and service worker interception. */
internal object BlockedResponses {
    /** About what `adsbygoogle.js` weighs. */
    private const val LIBRARY_SIZE = 160_000

    /** WebView sends available() as Content-Length and joins a header of that name to it ("0, 160000"). */
    private class SizeOnly(private val size: Int) : InputStream() {
        override fun available() = size
        override fun read() = -1
    }

    /** A transparent 1x1 GIF. */
    private const val EMPTY_IMAGE = "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"

    /**
     * What a blocked request receives: the lists' replacement, then a library surrogate. A blocked
     * image loads empty, since its error event is what "ad blocker detected" checks listen for; so
     * does one that a script fetches.
     */
    fun answer(
        context: Context, url: Uri, headers: Map<String, String>, type: String, verdict: AdVerdict, method: String = "GET",
    ): WebResourceResponse {
        val replacement = verdict.redirect?.let { dataUrl(it, headers) }
            ?: AdblockSurrogates.responseFor(context, url, headers)
            ?: (if (type == "image" || AdblockRequestClassifier.hasImageName(url)) dataUrl(EMPTY_IMAGE, headers) else null)
            ?: return blocked()
        // Keep the size hint specific to the library. A HEAD response never sends the replacement body.
        if (method.equals("HEAD", ignoreCase = true)) {
            replacement.data.close()
            val library = AdblockSurrogates.assetFor(url) == "adsbygoogle.js" && replacement.mimeType == "application/javascript"
            replacement.data = SizeOnly(if (library) LIBRARY_SIZE else 0)
        }
        return replacement
    }

    fun blocked() = WebResourceResponse("text/plain", "utf-8", "".byteInputStream()).apply {
        setStatusCodeAndReasonPhrase(403, "Blocked")
    }

    /** A blocked request answered with the filter list's `data:` replacement resource. */
    fun dataUrl(dataUrl: String, requestHeaders: Map<String, String>?): WebResourceResponse? {
        val comma = dataUrl.indexOf(',')
        if (!dataUrl.startsWith("data:") || comma < 0) return null
        val header = dataUrl.substring(5, comma)
        val body = dataUrl.substring(comma + 1)
        val bytes = try {
            if (header.endsWith(";base64")) Base64.decode(body, Base64.DEFAULT) else Uri.decode(body).toByteArray()
        } catch (_: IllegalArgumentException) {
            return null
        }
        val mime = header.substringBefore(';').ifEmpty { "text/plain" }
        return WebResourceResponse(mime, "utf-8", 200, "OK", AdblockSurrogates.replacementHeaders(requestHeaders), bytes.inputStream())
    }
}
