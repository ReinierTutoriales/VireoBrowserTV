package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.net.Uri
import com.reiniertutoriales.vireobrowsertv.Config
import androidx.core.net.toUri

internal object BridgePagePolicy {
    fun isPackagedHomePage(uri: Uri?): Boolean =
        uri != null && safeHomeAssetPath(uri.toString()) != null

    fun isNormalWebPage(uri: Uri?): Boolean {
        val scheme = uri?.scheme ?: return false
        return (scheme.equals("http", true) || scheme.equals("https", true)) &&
            uri.isHierarchical && !uri.host.isNullOrBlank() &&
            !uri.host.equals(Config.HOME_PAGE_URL.toUri().host, true)
    }
}
