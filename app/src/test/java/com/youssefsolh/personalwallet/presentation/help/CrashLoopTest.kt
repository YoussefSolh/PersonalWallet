package com.youssefsolh.personalwallet.presentation.help

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.StartWatch
import com.youssefsolh.personalwallet.di.DatabaseModule
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** With the real application and its real first activity: what the user meets after two crashes in a row. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class)
class CrashLoopTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()

    @Before
    fun setup() {
        mockkObject(DatabaseModule)
        every { DatabaseModule.provideWalletDatabase(any()) } throws IllegalStateException("The database must stay closed")
    }

    @After
    fun tearDown() = unmockkObject(DatabaseModule)

    private fun nextScreen(): Intent = shadowOf(app).nextStartedActivity

    @Test
    fun `the report comes before the database, and one tap leads on to the app`() {
        CrashNotes.of(app).write(NumberFormatException("Rent for Alex: 1250.00"))
        repeat(2) { StartWatch(app).onOpened() }

        val start = Robolectric.buildActivity(MainActivity::class.java).create()
        assertThat(start.get().isFinishing).isTrue()
        val report = nextScreen()
        assertThat(report.component!!.className).isEqualTo(CrashReportActivity::class.java.name)
        verify(exactly = 0) { DatabaseModule.provideWalletDatabase(any()) }

        Robolectric.buildActivity(CrashReportActivity::class.java, report).setup().use {
            rule.waitUntilAtLeastOneExists(hasText("java.lang.NumberFormatException", substring = true), WAIT_MS)
            rule.onNode(hasText("Alex", substring = true)).assertDoesNotExist()

            rule.onNode(hasText(app.getString(R.string.crash_open_app))).performClick()
            assertThat(nextScreen().component!!.className).isEqualTo(MainActivity::class.java.name)
            assertThat(it.get().isFinishing).isTrue()
        }
        verify(exactly = 0) { DatabaseModule.provideWalletDatabase(any()) }
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
