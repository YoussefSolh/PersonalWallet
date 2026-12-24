package com.youssefsolh.personalwallet.data.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** What the buttons of a bill's notification do. */
enum class ReminderAction { ADD, LATER }

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ReminderReceiverDependencies {
    fun reminderPlanner(): ReminderPlanner
    fun reminderAnswers(): ReminderAnswers
}

private fun dependencies(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, ReminderReceiverDependencies::class.java)

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Keeps the app alive until [work] is done. The system allows some seconds. */
private fun BroadcastReceiver.finishAfter(work: suspend () -> Unit) {
    val pending = goAsync()
    scope.launch {
        try {
            work()
        } catch (e: Exception) {
            Log.w("ReminderReceiver", "Handling a broadcast failed", e)
        } finally {
            pending.finish()
        }
    }
}

/**
 * Plans the reminders again when the plan no longer fits the clock on the wall: after the time or
 * the time zone was changed, after a restart, and after an update of the app.
 */
class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                finishAfter { dependencies(context).reminderPlanner().plan() }
        }
    }
}

/** Gets the taps on the buttons of a bill's notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = ReminderAction.entries.firstOrNull { it.name == intent.action } ?: return
        val ruleId = intent.getStringExtra(RULE) ?: return
        val index = intent.getIntExtra(INDEX, -1)
        finishAfter { dependencies(context).reminderAnswers().answer(action, ruleId, index) }
    }

    companion object {
        private const val RULE = "rule"
        private const val INDEX = "index"

        fun pendingIntent(context: Context, action: ReminderAction, ruleId: String, index: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ReminderActionReceiver::class.java)
                    .setAction(action.name)
                    // Tells the intents of two bills apart, which extras alone do not
                    .setData(Uri.fromParts("bill", "$ruleId/$index", null))
                    .putExtra(RULE, ruleId)
                    .putExtra(INDEX, index),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
