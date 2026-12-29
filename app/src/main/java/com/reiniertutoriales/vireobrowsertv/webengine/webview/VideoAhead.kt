package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.content.Context
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.reiniertutoriales.vireobrowsertv.adblock.InjectedScript

/**
 * Registers video_ahead.js at document start in every frame (players usually live in iframes). It
 * must see the player's first request, so WebView versions without document-start scripts go without it.
 */
internal object VideoAhead {
    @Volatile private var source: String? = null

    fun install(view: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        WebViewCompat.addDocumentStartJavaScript(view, script(view.context), setOf("*"))
    }

    private fun script(context: Context): String = source ?: synchronized(this) {
        source ?: InjectedScript.prepare(
            context.assets.open("video_ahead.js").bufferedReader().use { it.readText() }
        ).also { source = it }
    }
}
