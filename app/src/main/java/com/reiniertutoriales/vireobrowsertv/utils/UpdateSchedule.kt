package com.reiniertutoriales.vireobrowsertv.utils

import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * When the generic build looks for a new release by itself: at most once a day, counted from the
 * last check that reached GitHub. A clock set backwards makes the check due again.
 */
internal object UpdateSchedule {
    const val LAST_CHECK_KEY = "release_checked_at"
    private const val FAILED_CHECK_KEY = "release_failed_at"
    const val INTERVAL_MS = 24L * 60 * 60 * 1000
    const val RETRY_MS = 60L * 60 * 1000

    fun delayUntilDue(prefs: SharedPreferences, now: Long): Long {
        val last = prefs.getLong(LAST_CHECK_KEY, 0L)
        val failure = prefs.getLong(FAILED_CHECK_KEY, 0L)
        val wait = if (failure > last) RETRY_MS else INTERVAL_MS
        val since = maxOf(last, failure)
        if (since <= 0L || now < since) return 0L
        return (wait - (now - since)).coerceAtLeast(0L)
    }

    fun isDue(prefs: SharedPreferences, now: Long): Boolean = delayUntilDue(prefs, now) == 0L

    fun checked(prefs: SharedPreferences, now: Long) = prefs.edit {
        putLong(LAST_CHECK_KEY, now)
        remove(FAILED_CHECK_KEY)
    }

    fun failed(prefs: SharedPreferences, now: Long) = prefs.edit { putLong(FAILED_CHECK_KEY, now) }
}
