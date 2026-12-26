package com.youssefsolh.personalwallet.data.reminders

import android.annotation.SuppressLint
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.eventually
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

/** At which times the system is asked to wake the app. */
@SuppressLint("RestrictedApi")
class ReminderPlannerTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val store = FakeReminderStore()
    private val appLock = MutableStateFlow(false)
    private val notifier: ReminderNotifier = mockk(relaxed = true)

    /** The next time of each run that is planned now. */
    private val planned = mutableMapOf<String, Long>()

    /** What can be taken back together, by the name of the run. */
    private val tags = mutableMapOf<String, Set<String>>()
    private val workManager: WorkManager = mockk {
        every { enqueueUniquePeriodicWork(any(), any(), any<PeriodicWorkRequest>()) } answers {
            // Any other policy would stop a run that is going on, or keep an old time
            assertThat(secondArg<ExistingPeriodicWorkPolicy>()).isEqualTo(ExistingPeriodicWorkPolicy.UPDATE)
            val spec = thirdArg<PeriodicWorkRequest>().workSpec
            assertThat(spec.intervalDuration).isEqualTo(TimeUnit.DAYS.toMillis(1))
            planned[firstArg()] = spec.nextScheduleTimeOverride
            mockk()
        }
        every { cancelUniqueWork(any()) } answers {
            planned.remove(firstArg<String>())
            mockk()
        }
        every { enqueueUniqueWork(any(), any(), any<OneTimeWorkRequest>()) } answers {
            assertThat(secondArg<ExistingWorkPolicy>()).isEqualTo(ExistingWorkPolicy.REPLACE)
            planned[firstArg()] = thirdArg<OneTimeWorkRequest>().workSpec.initialDelay
            tags[firstArg()] = thirdArg<OneTimeWorkRequest>().tags
            mockk()
        }
        every { cancelAllWorkByTag(any()) } answers {
            tags.filterValues { firstArg<String>() in it }.keys.forEach(planned::remove)
            mockk()
        }
        every { pruneWork() } returns mockk()
    }

    private fun planner(store: ReminderStore = this.store) =
        ReminderPlanner(
            mockk(), store, mockk<UserPreferences> { every { appLockEnabled } returns appLock }, notifier,
            FirstContent(longestWait = 0, pause = 0)
        ).also { it.workManager = { workManager } }

    private fun day(text: String): Long = LocalDays.number(time.at(text))

    @Test
    fun `the daily run is planned even when every reminder is off, because it also adds what is due`() = runTest {
        store.update { it.copy(bills = false, debts = false, added = false) }
        planner().plan(time.at("2026-03-15T07:00"))
        assertThat(planned).containsExactly("reminders_daily", time.at("2026-03-15T09:00"))
    }

    @Test
    fun `the evening is planned only while it is switched on`() = runTest {
        store.update { it.copy(evening = true, eveningTime = 21 * 60 + 15) }
        planner().plan(time.at("2026-03-15T07:00"))
        assertThat(planned["reminders_evening"]).isEqualTo(time.at("2026-03-15T21:15"))

        store.update { it.copy(evening = false) }
        planner().plan(time.at("2026-03-15T07:00"))
        assertThat(planned.keys).containsExactly("reminders_daily")
    }

    @Test
    fun `after today's run the next one is tomorrow, at the same time by the clock on the wall`() = runTest {
        store.dailyRun = day("2026-03-28")
        // The clocks go forward in the night
        planner().plan(time.at("2026-03-28T09:00"))
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-29T09:00"))
        assertThat(time.at("2026-03-29T09:00") - time.at("2026-03-28T09:00")).isEqualTo(TimeUnit.HOURS.toMillis(23))

        // And back in October
        store.dailyRun = day("2026-10-24")
        planner().plan(time.at("2026-10-24T09:00"))
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-10-25T09:00"))
        assertThat(time.at("2026-10-25T09:00") - time.at("2026-10-24T09:00")).isEqualTo(TimeUnit.HOURS.toMillis(25))
    }

    @Test
    fun `a run that was missed while the phone was off is made up for right away`() = runTest {
        store.dailyRun = day("2026-03-13")
        val now = time.at("2026-03-15T14:20")
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(now)
    }

    @Test
    fun `in another time zone it is planned for the morning there`() = runTest {
        store.dailyRun = day("2026-03-15")
        val now = time.at("2026-03-15T12:00")
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))

        // Noon in Berlin is 20:00 in Tokyo: the next morning there comes eight hours earlier
        time.moveTo("Asia/Tokyo")
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
        // And in New York it is the same morning again, on which everything was mentioned already
        time.moveTo("America/New_York")
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
    }

    @Test
    fun `when the clock is set back, days that were done with a wrong clock do not count`() = runTest {
        // The phone believed it was 2031
        store.dailyRun = LocalDays.number(time.at("2031-01-01"))
        planner().plan(time.at("2026-03-15T07:00"))
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-15T09:00"))
    }

    @Test
    fun `a run that could not note its day comes on the next one, and not at once again and again`() = runTest {
        store.update { it.copy(evening = true) }
        // The app is not set up yet, or its data could not be read: no day is noted
        val now = time.at("2026-03-15T21:30")
        planner().plan(now)
        assertThat(planned).containsExactly("reminders_daily", now, "reminders_evening", now)
        planner().plan(now, justRan = ReminderWorker.DAILY)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
        planner().plan(now, justRan = ReminderWorker.EVENING)
        assertThat(planned["reminders_evening"]).isEqualTo(time.at("2026-03-16T20:00"))
        // Opened again, the app tries once more
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(now)
    }

    @Test
    fun `when notifications are allowed later on a day, what was not told comes at once`() = runTest {
        val now = time.at("2026-03-15T14:00")
        store.dailyRun = day("2026-03-15")
        store.told = day("2026-03-14")
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
        every { notifier.isAllowed() } returns true
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(now)
        // But that run is not followed by the next at once
        planner().plan(now, justRan = ReminderWorker.DAILY)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
        store.told = day("2026-03-15")
        planner().plan(now)
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
        // Before the time of the day the run is still to come
        store.dailyRun = day("2026-03-15")
        planner().plan(time.at("2026-03-16T07:00"))
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-16T09:00"))
    }

    @Test
    fun `the answer to Android's question is noticed when the app is in front again`() = runTest {
        val planner = planner()
        every { notifier.isAllowed() } returns true
        planner.onAppInFront()
        every { notifier.isAllowed() } returns false
        planner.onAppInFront()
        planner.onAppInFront()
        Thread.sleep(50)
        verify(exactly = 0) { workManager.enqueueUniquePeriodicWork(any(), any(), any<PeriodicWorkRequest>()) }
        every { notifier.isAllowed() } returns true
        planner.onAppInFront()
        eventually { verify(exactly = 1) { workManager.enqueueUniquePeriodicWork("reminders_daily", any(), any<PeriodicWorkRequest>()) } }
    }

    @Test
    fun `later is in three hours, or in the morning when that would be at night`() = runTest {
        val noon = time.at("2026-03-15T12:00")
        assertThat(planner().remindLater("power", 2, noon)).isEqualTo(time.at("2026-03-15T15:00"))
        assertThat(planned["reminders_later:power"]).isEqualTo(TimeUnit.HOURS.toMillis(3))

        val evening = time.at("2026-03-15T20:00")
        assertThat(planner().remindLater("power", 2, evening)).isEqualTo(time.at("2026-03-16T09:00"))
        assertThat(planned["reminders_later:power"]).isEqualTo(TimeUnit.HOURS.toMillis(13))
    }

    @Test
    fun `when all data is deleted, no bill is left that could come back`() = runTest {
        planner().plan(time.at("2026-03-15T07:00"))
        planner().remindLater("power", 2, time.at("2026-03-15T12:00"))
        planner().remindLater("rent", 7, time.at("2026-03-15T12:00"))

        planner().forgetLater()

        assertThat(planned.keys).containsExactly("reminders_daily")
    }

    @Test
    fun `a failure while planning does not reach the app`() = runTest {
        val broken = object : ReminderStore by store {
            override val settings: Flow<Nothing> = flow { throw IllegalStateException("disk") }
        }
        planner(broken).plan(time.at("2026-03-15T07:00"))
        assertThat(planned).isEmpty()
    }

    @Test
    fun `switching app lock on takes away what is shown, because it may name something`() = runTest {
        val planner = planner()
        planner.onAppShown()
        planner.onAppShown()
        eventually { verify(atLeast = 2) { workManager.enqueueUniquePeriodicWork("reminders_daily", any(), any<PeriodicWorkRequest>()) } }
        verify(exactly = 0) { notifier.coverNames() }

        // The first value has to be seen before the change, or it would look like the state at the start
        while (appLock.subscriptionCount.value == 0) Thread.sleep(5)
        appLock.value = true
        eventually { verify(exactly = 1) { notifier.coverNames() } }
        appLock.value = false
        appLock.value = true
        eventually { verify(atLeast = 1) { notifier.coverNames() } }
    }

    @Test
    fun `after a restore a run of today is done again at once, and one that is still to come stays`() = runTest {
        val yesterday = day("2026-03-14")
        store.dailyRun = day("2026-03-15")
        store.told = day("2026-03-15")
        planner().startOver(time.at("2026-03-15T14:00"))
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-15T14:00"))
        assertThat(listOf(store.dailyRun, store.told)).containsExactly(yesterday, yesterday)
        verify { notifier.removeAll() }

        // The days on which nothing could be told are still made up for
        store.told = day("2026-03-10")
        store.dailyRun = yesterday
        planner().startOver(time.at("2026-03-15T07:00"))
        assertThat(planned["reminders_daily"]).isEqualTo(time.at("2026-03-15T09:00"))
        assertThat(listOf(store.dailyRun, store.told)).containsExactly(yesterday, day("2026-03-10")).inOrder()
    }

    @Test
    fun `what was told is forgotten on the next day, also while the phone shows nothing`() = runTest {
        every { notifier.isAllowed() } returns false
        store.setToldOn(day("2026-03-15"), setOf("a"))
        planner().plan(time.at("2026-03-15T20:00"))
        assertThat(store.toldContents).isNotNull()
        planner().plan(time.at("2026-03-16T09:00"), justRan = ReminderWorker.DAILY)
        assertThat(store.toldContents).isNull()
    }

    @Test
    fun `at the start it is looked for what must not be shown any more`() = runTest {
        appLock.value = true
        planner().run { onAppShown(); onAppShown() }
        eventually { coVerify(exactly = 1) { notifier.coverLeftovers() } }
    }

    @Test
    fun `the runs are planned also when what was told can't be forgotten`() = runTest {
        store.isNoteBroken = true
        store.update { it.copy(evening = true, eveningTime = 21 * 60) }
        planner().plan(time.at("2026-03-15T07:00"))
        assertThat(planned).containsExactly("reminders_daily", time.at("2026-03-15T09:00"), "reminders_evening", time.at("2026-03-15T21:00"))
    }

    @Test
    fun `after a restore a run of today is done again also when the notifications can't be removed`() = runTest {
        every { notifier.removeAll() } throws IllegalStateException("busy")
        store.dailyRun = day("2026-03-15")
        val now = time.at("2026-03-15T14:00")
        planner().startOver(now)
        assertThat(planned["reminders_daily"]).isEqualTo(now)
    }
}
