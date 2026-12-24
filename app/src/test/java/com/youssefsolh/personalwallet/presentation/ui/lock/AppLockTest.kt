package com.youssefsolh.personalwallet.presentation.ui.lock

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
    fun `but not for ever`() {
        AppLock.expectReturn()
        leaveFor(AppLock.RELOCK_AFTER_MS + 1)
        assertThat(AppLock.unlocked.value).isFalse()
    }
}
