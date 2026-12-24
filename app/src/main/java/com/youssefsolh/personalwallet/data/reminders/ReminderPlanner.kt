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
            userPreferences.appLockEnabled.distinctUntilChanged().drop(1).collect { isOn -> if (isOn) notifier.removeAll() }
        }
    }

    /** The daily run is always planned, because it also adds what is due. */
    suspend fun plan(now: Long = System.currentTimeMillis()) {
        resultOf {
            val settings = store.settings.first()
            planRun(ReminderWorker.DAILY, ReminderTimes.next(now, settings.morningTime, store.lastDailyRun()))
            if (settings.evening) {
                planRun(ReminderWorker.EVENING, ReminderTimes.next(now, settings.eveningTime, store.lastEvening()))
            } else {
                workManager().cancelUniqueWork(ReminderWorker.EVENING)
            }
        }.onFailure { Log.w("ReminderPlanner", "Planning the reminders failed", it) }
    }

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
