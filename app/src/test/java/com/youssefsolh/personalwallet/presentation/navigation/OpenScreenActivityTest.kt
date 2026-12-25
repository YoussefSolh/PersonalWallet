package com.youssefsolh.personalwallet.presentation.navigation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.MainActivity
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class OpenScreenActivityTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val realClock = OpenRequests.clock
    private var now = 1_000L

    @Before
    fun setClock() {
        OpenRequests.clock = { now }
        OpenRequests.take()
    }

    @After
    fun resetClock() {
        OpenRequests.take()
        OpenRequests.clock = realClock
    }

    /** What the activity starts after it was opened with [intent]. */
    private fun open(intent: Intent): Intent {
        val activity = Robolectric.buildActivity(OpenScreenActivity::class.java, intent).create().get()
        assertThat(activity.isFinishing).isTrue()
        return shadowOf(activity).nextStartedActivity
    }

    @Test
    fun `the app is started like from the launcher, and the screen waits until it is asked for`() {
        val started = open(OpenScreenActivity.intent(context, OutsideScreen.DEBT, "d1"))

        assertThat(started.component).isEqualTo(ComponentName(context, MainActivity::class.java))
        assertThat(started.action).isEqualTo(Intent.ACTION_MAIN)
        assertThat(started.categories).containsExactly(Intent.CATEGORY_LAUNCHER)
        assertThat(started.extras).isNull()
        assertThat(started.data).isNull()

        assertThat(OpenRequests.take()).isEqualTo(PersonDebtRoute("d1"))
        assertThat(OpenRequests.take()).isNull()
    }

    @Test
    fun `anything that is not on the list only opens the app`() {
        for (extra in listOf("PersonDebtRoute", "debt", "")) {
            open(Intent(context, OpenScreenActivity::class.java).putExtra("screen", extra))
            assertThat(OpenRequests.take()).isNull()
        }
        open(Intent(context, OpenScreenActivity::class.java))
        assertThat(OpenRequests.take()).isNull()
        // A screen for one of several needs to know which
        open(OpenScreenActivity.intent(context, OutsideScreen.DEBT))
        assertThat(OpenRequests.take()).isNull()
    }

    @Test
    fun `a request that waited for too long is dropped, and a newer one takes the place of an older`() {
        OpenRequests.ask(DebtsRoute)
        now += OpenRequests.MAX_WAIT_MS + 1
        assertThat(OpenRequests.take()).isNull()

        OpenRequests.ask(DebtsRoute)
        OpenRequests.ask(RecurringRoute)
        now += OpenRequests.MAX_WAIT_MS
        assertThat(OpenRequests.take()).isEqualTo(RecurringRoute)
    }

    @Test
    fun `each target has a pending intent of its own that nobody can change`() {
        val intents = listOf(
            OpenScreenActivity.pendingIntent(context, OutsideScreen.DEBT, "d1"),
            OpenScreenActivity.pendingIntent(context, OutsideScreen.DEBT, "d2"),
            OpenScreenActivity.pendingIntent(context, OutsideScreen.DEBTS)
        )
        assertThat(intents.toSet()).hasSize(3)
        intents.forEach { assertThat(shadowOf(it).isImmutable).isTrue() }
        assertThat(OpenScreenActivity.pendingIntent(context, OutsideScreen.DEBT, "d1")).isEqualTo(intents[0])
    }

    @Test
    fun `no other app can start it`() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, OpenScreenActivity::class.java), 0)
        assertThat(info.exported).isFalse()
    }
}
