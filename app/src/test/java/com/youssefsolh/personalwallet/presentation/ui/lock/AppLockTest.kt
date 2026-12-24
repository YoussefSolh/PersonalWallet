package com.youssefsolh.personalwallet.presentation.ui.lock

import android.content.ActivityNotFoundException
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test

class AppLockTest {

    private val realClock = AppLock.clock
    private var now = 1_000L

    @Before
    fun unlock() {
        AppLock.clock = { now }
        AppLock.onAppShown()
        AppLock.markUnlocked()
    }

    @After
    fun restoreClock() {
        AppLock.clock = realClock
    }

    private fun leaveFor(millis: Long) {
        AppLock.onAppHidden()
        now += millis
        AppLock.onAppShown()
        AppLock.onAppInFront()
    }

    /** A share sheet or an account chooser: the app stays visible behind it and is not stopped. */
    private fun openAndCloseSheetFor(millis: Long) {
        AppLock.expectReturn()
        now += millis
        AppLock.onAppInFront()
    }

    @Test
    fun `leaving the app locks it at once`() {
        leaveFor(1)
        assertThat(AppLock.unlocked.value).isFalse()
    }

    @Test
    fun `a screen the app opened itself leaves time to come back`() {
        AppLock.expectReturn()
        leaveFor(AppLock.RELOCK_AFTER_MS)
        assertThat(AppLock.unlocked.value).isTrue()

        // That was for one time only
        leaveFor(1)
        assertThat(AppLock.unlocked.value).isFalse()
    }

    @Test
    fun `nobody is expected back from an app that is not there`() {
        assertThat(leaving { throw ActivityNotFoundException() }).isFalse()
        leaveFor(1)
        assertThat(AppLock.unlocked.value).isFalse()

        AppLock.markUnlocked()
        assertThat(leaving { }).isTrue()
        leaveFor(1)
        assertThat(AppLock.unlocked.value).isTrue()
    }

    @Test
    fun `but not for ever`() {
        AppLock.expectReturn()
        leaveFor(AppLock.RELOCK_AFTER_MS + 1)
        assertThat(AppLock.unlocked.value).isFalse()
    }

    @Test
    fun `closing a share sheet does not lock the app`() {
        openAndCloseSheetFor(AppLock.RELOCK_AFTER_MS + 1)
        assertThat(AppLock.unlocked.value).isTrue()
    }

    @Test
    fun `once a share sheet is closed, leaving the app locks it at once again`() {
        openAndCloseSheetFor(1_000)
        now += 600_000
        leaveFor(1)
        assertThat(AppLock.unlocked.value).isFalse()
    }

    @Test
    fun `an app chosen in the share sheet leaves time to come back, however long choosing took`() {
        AppLock.expectReturn()
        now += 600_000
        leaveFor(AppLock.RELOCK_AFTER_MS)
        assertThat(AppLock.unlocked.value).isTrue()
    }
}
