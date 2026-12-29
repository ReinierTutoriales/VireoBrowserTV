package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.app.ActivityManager
import android.app.Application
import androidx.core.content.getSystemService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SmallDeviceTest {
    private fun isSmall(megabytes: Long, lowRam: Boolean): Boolean {
        val manager = RuntimeEnvironment.getApplication().getSystemService<ActivityManager>()!!
        shadowOf(manager).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = megabytes shl 20 })
        shadowOf(manager).setIsLowRamDevice(lowRam)
        return VideoScripts.isSmallDevice(manager)
    }

    @Test fun aTvOfOneGigabyteOrMarkedAsLowMemoryReadsLessAhead() {
        assertEquals(listOf(true, true, false, false, true),
            listOf(isSmall(930, false), isSmall(1024, false), isSmall(1450, false), isSmall(2900, false), isSmall(1900, true)))
        assertEquals(false, VideoScripts.isSmallDevice(null))
    }
}
