package com.reiniertutoriales.vireobrowsertv.activity.main

import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opens the connection to a site while its card or suggestion has focus, so OK finds DNS and TLS
 * already done. Nothing is requested: only the origin is used, never the path or the query. Focus
 * passing over a row of cards connects to none of them, and private mode never connects ahead.
 */
internal class ConnectionWarmup(
    private val scope: () -> CoroutineScope,
    private val allowed: () -> Boolean,
    private val connect: (String) -> Unit,
) {
    private var pending: Job? = null

    /** The address OK would open now; null when focus is on nothing that opens one. */
    fun onFocus(url: String?) {
        pending?.cancel()
        pending = null
        val origin = url?.let(::originOf) ?: return
        pending = scope().launch {
            delay(DWELL_MS)
            // Checked now, not when focus arrived: private mode can start during the wait.
            if (allowed()) connect(origin)
        }
    }

    internal companion object {
        /** Longer than the key repeat of a held D-pad, shorter than a person takes to press OK. */
        const val DWELL_MS = 200L

        /** Null for anything but a public web address. */
        fun originOf(url: String): String? {
            val uri = url.toUri()
            val scheme = uri.scheme?.lowercase()?.takeIf { it == "https" || it == "http" } ?: return null
            val host = uri.host?.takeIf { it.isNotEmpty() && !LocalNetworkAccess.isLocalName(it) } ?: return null
            return if (uri.port == -1) "$scheme://$host/" else "$scheme://$host:${uri.port}/"
        }
    }
}
