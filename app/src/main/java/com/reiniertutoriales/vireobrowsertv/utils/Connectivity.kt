package com.reiniertutoriales.vireobrowsertv.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService

internal fun NetworkCapabilities.canBrowseInternet(): Boolean =
    hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        !hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)

/** Uses the same policy as the default-network callback, even before it reports. */
fun Context.hasInternet(): Boolean {
    val connectivity = getSystemService<ConnectivityManager>() ?: return false
    val network = connectivity.activeNetwork ?: return false
    return connectivity.getNetworkCapabilities(network)?.canBrowseInternet() == true
}
