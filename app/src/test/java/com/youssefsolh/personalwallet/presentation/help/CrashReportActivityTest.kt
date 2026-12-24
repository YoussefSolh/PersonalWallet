package com.youssefsolh.personalwallet.presentation.help

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.StartWatch
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The way from the start of the app to the report, when the app crashes again and again. */
@RunWith(RobolectricTestRunner::class)
class CrashReportActivityTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notes = CrashNotes.of(context)

    /** Opens the app. It stays open unless [crash] is set, and what it did instead of opening is returned. */
    private fun open(crash: Boolean): Intent? {
        val app = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val reportFirst = CrashReportActivity.comesFirst(app.get())
        assertThat(app.get().isFinishing).isEqualTo(reportFirst)
        if (reportFirst) return shadowOf(app.get()).nextStartedActivity
        if (crash) {
            notes.write(IllegalStateException())
        } else {
            ShadowLooper.idleMainLooper(StartWatch.SETTLED_AFTER_MS + 1, TimeUnit.MILLISECONDS)
        }
        return null
    }

    @Test
    fun `after two crashes right after the start the report comes first`() {
        assertThat(open(crash = true)).isNull()
        assertThat(open(crash = true)).isNull()

        val report = open(crash = false)!!
        assertThat(report.component!!.className).isEqualTo(CrashReportActivity::class.java.name)

        // Whoever goes on gets to the app, and to the report again only after two more crashes
        assertThat(open(crash = true)).isNull()
        assertThat(open(crash = true)).isNull()
        assertThat(open(crash = false)).isNotNull()
    }

    @Test
    fun `an app that stays open for a while in between is not in a loop`() {
        open(crash = true)
        open(crash = false)
        assertThat(open(crash = true)).isNull()
        assertThat(open(crash = true)).isNull()
    }

    @Test
    fun `leaving the app right away is no crash`() {
        repeat(3) {
            val app = Robolectric.buildActivity(ComponentActivity::class.java).create()
            assertThat(CrashReportActivity.comesFirst(app.get())).isFalse()
            app.start().resume().pause().stop()
        }
        notes.write(IllegalStateException())
        assertThat(open(crash = false)).isNull()
    }

    @Test
    fun `without a report the app opens as always`() {
        repeat(4) {
            val app = Robolectric.buildActivity(ComponentActivity::class.java).create()
            assertThat(CrashReportActivity.comesFirst(app.get())).isFalse()
        }
    }
}
