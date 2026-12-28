package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.util.Log
import androidx.annotation.OptIn
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature

/** Network features of the WebView profile that every page uses. Main thread, after WebView started. */
internal object WebViewNetwork {
    private const val TAG = "WebViewNetwork"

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
}
