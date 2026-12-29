package com.reiniertutoriales.vireobrowsertv.activity.main

import android.net.Uri
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.adblock.RustAdBlockEngine
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class RaceAuditTest {
    @Test fun race() {
        val native = RustAdBlockEngine { "[]" }
        val model = AdBlocker(autoLoad = false)
        val page = Uri.parse("https://page.test")
        val passed = java.util.concurrent.atomic.AtomicInteger()
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val stop = java.util.concurrent.atomic.AtomicBoolean()
        model.installClient(native.compile("||ads.test^")!!, "test", null)
        val threads = List(4) { t -> kotlin.concurrent.thread { var n = 0
            while (!stop.get()) { asked.incrementAndGet(); if (!model.isAd(Uri.parse("https://ads.test/$t/${n++}"), "image", page)) passed.incrementAndGet() } } }
        repeat(20000) { model.installClient(native.compile("||ads.test^")!!, "test", null) }
        stop.set(true); threads.forEach { it.join() }; model.clear()
        java.io.File("/tmp/race.txt").writeText("cambios=20000 peticiones=$asked anuncios que pasaron=$passed\n")
    }
}
