package com.youssefsolh.personalwallet.longuse

import android.os.SystemClock

/**
 * The clock of the phone. The app sees it as the system's, because Robolectric answers
 * System.currentTimeMillis() in the packages that a test names in its @Config.
 */
class PhoneClock(start: Long) {
    var now: Long = 0L
        private set

    init {
        set(start)
    }

    fun pass(millis: Long) = set(now + millis)

    /** Also back in time, which Robolectric's clock only does when it is started anew. */
    fun set(time: Long) {
        if (time < now || now == 0L) restart.invoke(null)
        now = time
        check(SystemClock.setCurrentTimeMillis(time)) { "The clock can't be set" }
    }

    private companion object {
        val restart by lazy {
            Class.forName("org.robolectric.shadows.ShadowPausedSystemClock").getDeclaredMethod("reset").apply { isAccessible = true }
        }
    }
}
