package com.youssefsolh.personalwallet.data.reminders

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReminderTimes
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the system when to wake the app for the daily run and for the question in the evening.
 *
 * Every run asks for the next one at the right time by the clock on the wall; without that it would
 * come after 24 hours, which is not the same time when the clocks change. The system keeps the plan over a
 * restart. It has to be made again when the clock or the time zone is changed ([ClockChangeReceiver]),
 * and is made again each time the app is opened. That can be done at any time: what is
 * planned already stays, and what was missed is made up for.
 *
 * No exact alarm is needed: a reminder may come some minutes later.
 */
@Singleton
class ReminderPlanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: ReminderStore,
    private val userPreferences: UserPreferences,
    private val notifier: ReminderNotifier,
    private val firstContent: FirstContent
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lockWatch: Job? = null

    /** When the app was in front last, the phone did not allow it to show notifications. */
    private var wasDenied = false

    /** Tests set it. */
    internal var workManager: () -> WorkManager = { WorkManager.getInstance(context) }

    /** The activity calls it when the app is shown. */
    fun onAppShown() {
        scope.launch {
            firstContent.await()
            plan()
        }
        // What is shown when app lock is switched on may name people and amounts
        lockWatch = lockWatch ?: scope.launch {
            // It may have been on for long, with something still there from before
            resultOf { notifier.coverLeftovers() }.onFailure { Log.w("ReminderPlanner", "Looking through the notifications failed", it) }
            userPreferences.appLockEnabled.distinctUntilChanged().drop(1).collect { isOn ->
                if (isOn) resultOf { notifier.coverNames() }.onFailure { Log.w("ReminderPlanner", "Covering the notifications failed", it) }
            }
        }
    }

    /**
     * The activity calls it when the app comes to the front, also after a question of Android's over it. When notifications
     * have been allowed just now, what the phone could not tell before is made up for.
     */
    fun onAppInFront() {
        val isAllowed = notifier.isAllowed()
        if (isAllowed && wasDenied) scope.launch { plan() }
        wasDenied = !isAllowed
    }

    /**
     * The daily run is always planned, because it also adds what is due. The one that [justRan] is planned for its next day,
     * also when it could not do or note anything: it would otherwise come again at once, and again.
     */
    suspend fun plan(now: Long = System.currentTimeMillis(), justRan: String? = null) {
        resultOf {
            val settings = store.settings.first()
            val today = LocalDays.number(now)
            val lastRun = if (justRan == ReminderWorker.DAILY) today else store.lastDailyRun().takeUnless { canTellNow(today, it) }
            planRun(ReminderWorker.DAILY, ReminderTimes.next(now, settings.morningTime, lastRun))
            if (settings.evening) {
                planRun(ReminderWorker.EVENING, ReminderTimes.next(now, settings.eveningTime, if (justRan == ReminderWorker.EVENING) today else store.lastEvening()))
            } else {
                workManager().cancelUniqueWork(ReminderWorker.EVENING)
            }
        }.onFailure { Log.w("ReminderPlanner", "Planning the reminders failed", it) }
        // Here, because no other place is passed every day, also while the phone shows nothing
        resultOf { store.forgetTold(LocalDays.number(now)) }
            .onFailure { Log.w("ReminderPlanner", "What was told could not be forgotten", it) }
    }

    /**
     * After a restore, or when one was undone: what is shown speaks of data that is gone, and what is due today in the other
     * data has not been told of. So a run of today that is over is done again.
     */
    suspend fun startOver(now: Long = System.currentTimeMillis()) {
        resultOf { notifier.removeAll() }.onFailure { Log.w("ReminderPlanner", "The notifications could not be removed", it) }
        resultOf {
            val today = LocalDays.number(now)
            if (ReminderTimes.wasDoneOn(today, store.lastTold())) store.setLastTold(today - 1)
            if (ReminderTimes.wasDoneOn(today, store.lastDailyRun())) store.setLastDailyRun(today - 1)
        }.onFailure { Log.w("ReminderPlanner", "The reminders could not start over", it) }
        plan(now)
    }

    /** The run of today is over, but only now the phone allows what it had to say. */
    private suspend fun canTellNow(today: Long, lastRun: Long?): Boolean =
        ReminderTimes.wasDoneOn(today, lastRun) && store.lastTold().let { it != null && !ReminderTimes.wasDoneOn(today, it) } && notifier.isAllowed()

    private fun planRun(name: String, at: Long) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInputData(ReminderWorker.input(name))
            .setNextScheduleTimeOverride(at)
            .build()
        // Changes the plan without stopping a run that is going on, which may be the one that calls this
        workManager().enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Brings a bill back later today, or in the morning. Returns when. */
    suspend fun remindLater(ruleId: String, index: Int, now: Long = System.currentTimeMillis()): Long {
        val at = ReminderTimes.later(now, store.settings.first().morningTime)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .addTag(ReminderWorker.LATER)
            .setInputData(ReminderWorker.input(ReminderWorker.LATER, ruleId, index))
            .setInitialDelay(at - now, TimeUnit.MILLISECONDS)
            .build()
        workManager().enqueueUniqueWork(ReminderWorker.LATER + ruleId, ExistingWorkPolicy.REPLACE, request)
        return at
    }

    /** When all data is deleted: no bill is left that could come back. */
    fun forgetLater() {
        with(workManager()) {
            cancelAllWorkByTag(ReminderWorker.LATER)
            // Whatever was cancelled would otherwise still be listed for a while
            pruneWork()
        }
    }
}
