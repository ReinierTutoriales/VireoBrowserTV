package com.reiniertutoriales.vireobrowsertv.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class UpdateScheduleTest {
    private val prefs = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("update-schedule-test", Context.MODE_PRIVATE).apply { edit().clear().commit() }

    @Test fun aFirstRunChecksThenWaitsADay() {
        val now = 10L * UpdateSchedule.INTERVAL_MS
        assertTrue(UpdateSchedule.isDue(prefs, now))
        UpdateSchedule.checked(prefs, now)
        assertFalse(UpdateSchedule.isDue(prefs, now + UpdateSchedule.INTERVAL_MS - 1))
        assertTrue(UpdateSchedule.isDue(prefs, now + UpdateSchedule.INTERVAL_MS))
    }

    @Test fun aClockSetBackwardsMakesTheCheckDue() {
        val now = 10L * UpdateSchedule.INTERVAL_MS
        UpdateSchedule.checked(prefs, now)
        assertTrue(UpdateSchedule.isDue(prefs, now - 1))
    }

    @Test fun aFailedCheckDefersAutomaticRetriesAfterReturningToTheActivity() {
        val now = 10L * UpdateSchedule.INTERVAL_MS
        UpdateSchedule.failed(prefs, now)
        assertEquals(UpdateSchedule.RETRY_MS - 1, UpdateSchedule.delayUntilDue(prefs, now + 1))
        assertTrue(UpdateSchedule.isDue(prefs, now + UpdateSchedule.RETRY_MS))
        assertTrue(UpdateSchedule.isDue(prefs, now - 1))
        UpdateSchedule.checked(prefs, now + UpdateSchedule.RETRY_MS)
        assertEquals(UpdateSchedule.INTERVAL_MS, UpdateSchedule.delayUntilDue(prefs, now + UpdateSchedule.RETRY_MS))
    }

    @Test fun remainingDelaySchedulesTheExactDeadlineAndFirstRunIsDue() {
        assertEquals(0L, UpdateSchedule.delayUntilDue(prefs, 0L))
        val now = 10L * UpdateSchedule.INTERVAL_MS
        UpdateSchedule.checked(prefs, now)
        assertEquals(UpdateSchedule.INTERVAL_MS, UpdateSchedule.delayUntilDue(prefs, now))
        assertEquals(1L, UpdateSchedule.delayUntilDue(prefs, now + UpdateSchedule.INTERVAL_MS - 1))
        assertEquals(0L, UpdateSchedule.delayUntilDue(prefs, now + UpdateSchedule.INTERVAL_MS))
        assertEquals(0L, UpdateSchedule.delayUntilDue(prefs, now - 1))
    }
}
