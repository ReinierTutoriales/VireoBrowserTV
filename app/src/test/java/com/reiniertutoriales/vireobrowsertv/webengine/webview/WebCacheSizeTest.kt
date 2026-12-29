package com.reiniertutoriales.vireobrowsertv.webengine.webview

import com.reiniertutoriales.vireobrowsertv.webengine.webview.WebViewNetwork.CACHE_BYTES
import com.reiniertutoriales.vireobrowsertv.webengine.webview.WebViewNetwork.MIN_FREE_BYTES
import com.reiniertutoriales.vireobrowsertv.webengine.webview.WebViewNetwork.enlargeCache
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebCacheSizeTest {
    private val small = 20L shl 20

    @Test fun aSmallCacheGrowsWhenThereIsStorageToSpare() =
        assertTrue(enlargeCache(MIN_FREE_BYTES + CACHE_BYTES, small, automatic = true))

    @Test fun lowStorageKeepsOrRestoresTheSizeOfWebView() {
        assertFalse(enlargeCache(MIN_FREE_BYTES, small, automatic = true))
        assertFalse(enlargeCache(MIN_FREE_BYTES - 1, small, automatic = false))
    }

    @Test fun fillingTheCacheDoesNotShrinkIt() =
        assertTrue(enlargeCache(MIN_FREE_BYTES, small, automatic = false))

    @Test fun aCacheThatIsAlreadyLargerIsNeverReduced() {
        for (automatic in listOf(true, false)) {
            assertFalse(enlargeCache(MIN_FREE_BYTES * 8, CACHE_BYTES, automatic))
            assertFalse(enlargeCache(MIN_FREE_BYTES * 8, 320L shl 20, automatic))
        }
    }
}
