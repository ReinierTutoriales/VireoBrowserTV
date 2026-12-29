package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature

/** Network features of the WebView profile that every page uses. Main thread, after WebView started. */
internal object WebViewNetwork {
    private const val TAG = "WebViewNetwork"
    internal const val CACHE_BYTES = 128L shl 20
    internal const val MIN_FREE_BYTES = 1L shl 30

    /** Resolves [origin] and opens a connection to it, without requesting anything. Speed only: a failure is ignored. */
    @OptIn(Profile.ExperimentalPreconnect::class)
    fun preconnect(origin: String) {
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) ||
                !WebViewFeature.isFeatureSupported(WebViewFeature.PRECONNECT)) return
            ProfileStore.getInstance().getProfile(Profile.DEFAULT_PROFILE_NAME)?.preconnect(origin)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Connection ahead of the visit unavailable", error)
        }
    }

    /**
     * Gives the web cache [CACHE_BYTES] so that a second visit downloads less, on a WebView that lets the
     * app choose (151 and newer). WebView remembers the size, so it goes back to its own when storage runs
     * low. Not for the private process.
     */
    fun sizeCache(context: Context) {
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) ||
                !WebViewFeature.isFeatureSupported(WebViewFeature.HTTP_CACHE_MANAGER)) return
            val cache = ProfileStore.getInstance().getProfile(Profile.DEFAULT_PROFILE_NAME)?.httpCache ?: return
            val automatic = cache.isUsingDefaultQuota
            if (enlargeCache(context.cacheDir.usableSpace, cache.defaultQuotaBytes, automatic)) {
                if (automatic || cache.quotaBytes != CACHE_BYTES) cache.setQuotaBytes(CACHE_BYTES)
            } else if (!automatic) cache.useDefaultQuota()
        } catch (error: RuntimeException) {
            Log.w(TAG, "Web cache keeps its size", error)
        }
    }

    /**
     * Whether the cache gets [CACHE_BYTES]: never less than WebView's own size, and only with storage to
     * spare. Enlarging asks for the room it will take, so that filling it does not undo it.
     */
    internal fun enlargeCache(freeBytes: Long, defaultBytes: Long, automatic: Boolean): Boolean =
        defaultBytes < CACHE_BYTES && freeBytes >= MIN_FREE_BYTES + if (automatic) CACHE_BYTES else 0L
}
