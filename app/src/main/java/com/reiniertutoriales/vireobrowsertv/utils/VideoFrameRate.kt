package com.reiniertutoriales.vireobrowsertv.utils

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Build
import androidx.core.content.getSystemService
import androidx.core.view.ViewCompat
import kotlin.math.abs
import kotlin.math.roundToInt

/** Sets the screen to the frame rate of the film shown in fullscreen, and back to normal after it. */
internal object VideoFrameRate {
    /** What a display mode is for this choice; Display.Mode has no public constructor for tests. */
    data class Mode(val id: Int, val width: Int, val height: Int, val hz: Float)

    /**
     * The mode in which every frame of a [rate] fps video lasts the same, or null when [current]
     * already does that or no mode does. The resolution never changes.
     */
    fun choose(rate: Float, current: Mode, modes: List<Mode>): Mode? {
        if (rate !in 20f..61f || unevenness(rate, current.hz) < TOLERANCE) return null
        return modes.filter {
            it.width == current.width && it.height == current.height && it.hz <= MAX_HZ && unevenness(rate, it.hz) < TOLERANCE
            // 23.976 and 24 are one part in a thousand apart: the exact one first, then the fastest.
        }.minWithOrNull(compareBy({ unevenness(rate, it.hz) > EXACT }, { -it.hz }))
    }

    /** How far [hz] is from showing each frame a whole number of times. */
    private fun unevenness(rate: Float, hz: Float): Float {
        val times = hz / rate
        val whole = times.roundToInt()
        return if (whole < 1) 1f else abs(times - whole) / whole
    }

    /** Changing the mode blacks out the screen for a moment, so it is skipped if the owner turned matching off on the TV. */
    fun match(activity: Activity, rate: Float) {
        val display = ViewCompat.getDisplay(activity.window.decorView) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activity.getSystemService<DisplayManager>()
                ?.matchContentFrameRateUserPreference == DisplayManager.MATCH_CONTENT_FRAMERATE_NEVER) return
        fun of(mode: android.view.Display.Mode) = Mode(mode.modeId, mode.physicalWidth, mode.physicalHeight, mode.refreshRate)
        val mode = choose(rate, of(display.mode), display.supportedModes.map(::of)) ?: return
        request(activity, mode.id)
    }

    fun restore(activity: Activity) = request(activity, 0)

    private fun request(activity: Activity, id: Int) {
        val attributes = activity.window.attributes
        if (attributes.preferredDisplayModeId == id) return
        attributes.preferredDisplayModeId = id
        activity.window.attributes = attributes
    }

    private const val TOLERANCE = 0.002f
    private const val EXACT = 0.0005f
    private const val MAX_HZ = 61f
}
