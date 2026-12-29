package com.reiniertutoriales.vireobrowsertv.utils

import android.app.Application
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class FullscreenBackTest {
    /** Calls the last callback of the highest priority, as the system does. */
    private class Dispatcher : OnBackInvokedDispatcher {
        val callbacks = mutableListOf<Pair<Int, OnBackInvokedCallback>>()
        override fun registerOnBackInvokedCallback(priority: Int, callback: OnBackInvokedCallback) { callbacks += priority to callback }
        override fun unregisterOnBackInvokedCallback(callback: OnBackInvokedCallback) { callbacks.removeAll { it.second === callback } }
        fun back() = callbacks.last { it.first == callbacks.maxOf { entry -> entry.first } }.second.onBackInvoked()
    }

    @Test fun theBrowserGoesBeforeTheCallbackChromiumRegistersForItsVideo() {
        val dispatcher = Dispatcher()
        val answered = mutableListOf<String>()
        val back = FullscreenBack(dispatcher) { answered += "browser" }
        // Chromium registers when its fullscreen view is attached, after the browser.
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { answered += "chromium" }
        dispatcher.back()
        assertEquals(listOf("browser"), answered)
        back.release()
        dispatcher.back()
        assertEquals("Nothing is left in front once the video is closed", listOf("browser", "chromium"), answered)
    }
}
