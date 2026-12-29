package com.reiniertutoriales.vireobrowsertv.utils

import com.reiniertutoriales.vireobrowsertv.utils.VideoFrameRate.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFrameRateTest {
    // The modes of a real Android TV box.
    private val modes = listOf(59.94f, 60f, 50f, 29.97f, 30f, 25f, 23.976f, 24f)
        .flatMapIndexed { index, hz -> listOf(Mode(index, 3840, 2160, hz), Mode(100 + index, 1920, 1080, hz)) }
    private val normal = modes.first { it.hz == 60f && it.height == 2160 }

    private fun hz(rate: Float, current: Mode = normal) = VideoFrameRate.choose(rate, current, modes)?.hz

    @Test
    fun filmsGetTheirOwnRate() {
        assertEquals(24f, hz(24f))
        assertEquals(23.976f, hz(23.976f))
        assertEquals(50f, hz(25f))
        assertEquals(50f, hz(50f))
    }

    @Test
    fun noChangeWhenTheScreenAlreadyShowsEveryFrameEvenly() {
        assertNull(hz(30f))
        assertNull(hz(29.97f))
        assertNull(hz(60f))
        assertNull(hz(59.94f))
        assertNull(hz(24f, modes.first { it.hz == 24f }))
    }

    @Test
    fun theResolutionIsKept() {
        assertEquals(2160, VideoFrameRate.choose(24f, normal, modes)?.height)
        assertNull(VideoFrameRate.choose(24f, normal, modes.filter { it.height == 1080 || it.hz >= 50f }))
    }

    @Test
    fun ratesThatNoScreenHasChangeNothing() {
        assertNull(hz(15f))
        assertNull(hz(27.3f))
        assertNull(hz(Float.NaN))
        assertNull(hz(1000f))
    }

    @Test
    fun theModeOfAnEarlierVideoIsNotKeptForOneItDoesNotSuit() {
        assertTrue(VideoFrameRate.fits(24f, 24f))
        assertTrue(VideoFrameRate.fits(30f, 60f))
        // No video, a rate no screen has and one this mode shows unevenly: back to the normal mode.
        for (rate in listOf(0f, Float.NaN, 27.3f, 25f, 30f, 60f)) assertFalse("$rate", VideoFrameRate.fits(rate, 24f))
        assertEquals(60f, hz(60f, modes.first { it.hz == 24f }))
    }
}
