package com.youssefsolh.personalwallet.presentation.ui.window

import android.app.Activity
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Toast
import com.youssefsolh.personalwallet.R

/**
 * Lets taps in [activity] count only when no window of another app lies over the place, and says so when one
 * did not count. Whoever uses a screen filter would think otherwise that the app hangs.
 *
 * Something that lies only next to the finger does not matter. Bubbles and small videos do so all the time,
 * and what is tapped can be seen.
 */
class CoveredNotice(private val activity: Activity) {
    private var next = 0L

    /** From Android 14 on this also keeps the content from services that are not declared as accessibility tools. */
    fun onCreate() {
        activity.window.decorView.filterTouchesWhenObscured = true
    }

    /** To be called with every touch, before anything else gets it. */
    fun onTouch(event: MotionEvent) {
        val isCovered = event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
        val now = SystemClock.elapsedRealtime()
        // Not at every tap: on older Android versions the notice itself lies over the app for a moment
        if (isCovered && event.actionMasked == MotionEvent.ACTION_DOWN && now >= next) {
            next = now + PAUSE_MS
            Toast.makeText(activity, R.string.screen_covered, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val PAUSE_MS = 10_000L
    }
}
