package com.reiniertutoriales.vireobrowsertv.utils

import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi

/**
 * Back while a video fills the window of [dispatcher]. Chromium registers a callback of its own for its fullscreen view, and
 * since Android 16 that one took the press: the video closed as if the page had done it, without the
 * browser's controls. This one goes first until [release].
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class FullscreenBack(private val dispatcher: OnBackInvokedDispatcher, onBack: () -> Unit) {
    private val callback = OnBackInvokedCallback { onBack() }

    init {
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
    }

    fun release() = dispatcher.unregisterOnBackInvokedCallback(callback)
}
