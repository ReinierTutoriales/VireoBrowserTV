package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.webkit.CookieManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Cookie operations that must finish before the caller goes on. */
object CookieJar {
    /**
     * Removes every cookie and writes the empty store to disk. removeAllCookies is asynchronous and
     * answers on the calling thread's Looper; the flush comes only after the removal is confirmed,
     * on [io], because it blocks on disk writes.
     */
    suspend fun clear(cookies: CookieManager = CookieManager.getInstance(), io: CoroutineDispatcher = Dispatchers.IO) {
        // Cancellation of the caller must not interrupt the irreversible cookie removal/flush.
        withContext(NonCancellable) {
            suspendCancellableCoroutine { done ->
                cookies.removeAllCookies { if (done.isActive) done.resume(Unit) }
            }
            withContext(io) { cookies.flush() }
        }
    }
}
