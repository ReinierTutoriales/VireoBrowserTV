package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.app.ActivityManager
import android.content.Context
import android.webkit.WebView
import androidx.core.content.getSystemService
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.reiniertutoriales.vireobrowsertv.adblock.InjectedScript
import java.util.concurrent.ConcurrentHashMap

/**
 * Registers the video scripts at document start in every frame (players usually live in iframes).
 * They must see the player from the beginning, so WebView versions without document-start scripts
 * go without them.
 */
internal object VideoScripts {
    private val sources = ConcurrentHashMap<String, String>()

    fun install(view: WebView, asset: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        WebViewCompat.addDocumentStartJavaScript(view, source(view.context, asset), setOf("*"))
    }

    internal fun source(context: Context, asset: String): String = sources.getOrPut(asset) {
        InjectedScript.prepare(context.assets.open(asset).bufferedReader().use { it.readText() }
            .replace("__VIREO_SMALL_DEVICE__", isSmallDevice(context.getSystemService<ActivityManager>()).toString()))
    }

    /** Asked to Android: `navigator.deviceMemory` is missing on http pages. TVs of 1 GB report somewhat less. */
    internal fun isSmallDevice(manager: ActivityManager?): Boolean {
        if (manager == null) return false
        if (manager.isLowRamDevice) return true
        return ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem <= SMALL_DEVICE_BYTES
    }

    private const val SMALL_DEVICE_BYTES = 1_200_000_000L
}
