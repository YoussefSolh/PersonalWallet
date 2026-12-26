package com.youssefsolh.personalwallet.data.reminders

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Runs when the system wakes the app at a planned time, see [ReminderPlanner]. The work itself is in [ReminderRuns]. */
class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun reminderRuns(): ReminderRuns
        fun reminderPlanner(): ReminderPlanner
    }

    override suspend fun doWork(): Result {
        val app = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        val now = System.currentTimeMillis()
        val outcome = resultOf {
            when (val run = inputData.getString(RUN)) {
                DAILY -> app.reminderRuns().daily(now)
                EVENING -> app.reminderRuns().evening(now)
                LATER -> app.reminderRuns().later(inputData.getString(RULE).orEmpty(), inputData.getInt(INDEX, -1), now)
                else -> Log.w(TAG, "Unknown run $run")
            }
        }.onFailure { Log.w(TAG, "A run of the reminders failed", it) }

        // The database may be busy or the phone short of memory: try again a few times, then wait for the next run
        if (outcome.isFailure && runAttemptCount < MAX_ATTEMPTS) return Result.retry()
        // Whatever became of it, this run is over. Its next one is not now again
        app.reminderPlanner().plan(justRan = inputData.getString(RUN))
        return Result.success()
    }

    companion object {
        /** The runs, which are also the names the system keeps them under. */
        const val DAILY = "reminders_daily"
        const val EVENING = "reminders_evening"
        const val LATER = "reminders_later:"

        private const val RUN = "run"
        private const val RULE = "rule"
        private const val INDEX = "index"
        private const val TAG = "ReminderWorker"
        private const val MAX_ATTEMPTS = 3

        fun input(run: String, ruleId: String? = null, index: Int = -1): Data =
            workDataOf(RUN to run, RULE to ruleId, INDEX to index)
    }
}
