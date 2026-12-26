package com.youssefsolh.personalwallet.data.reminders

import android.app.KeyguardManager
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

/** Gets the taps on the buttons in the notifications of bills and of cards. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == CARD_TOMORROW) {
            val cardId = intent.getStringExtra(CARD) ?: return
            val closingDay = intent.getLongExtra(CLOSING_DAY, -1)
            finishAfter { dependencies(context).reminderAnswers().putOffCard(cardId, closingDay) }
            return
        }
        val action = ReminderAction.entries.firstOrNull { it.name == intent.action } ?: return
        val ruleId = intent.getStringExtra(RULE) ?: return
        val index = intent.getIntExtra(INDEX, -1)
        finishAfter {
            val answers = dependencies(context).reminderAnswers()
            // Nothing is booked on a locked phone, whatever notification the button belongs to
            if (action != ReminderAction.ADD || isUnlockedSoon(context)) answers.answer(action, ruleId, index) else answers.addInTheApp(ruleId, index)
        }
    }

    /** Android sends the tap as soon as the phone's owner has proved who they are, a moment before the phone counts as unlocked. */
    private suspend fun isUnlockedSoon(context: Context): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return withTimeoutOrNull(UNLOCKS_WITHIN_MILLIS) {
            while (keyguard.isDeviceLocked) delay(LOOKS_EVERY_MILLIS)
            true
        } ?: false
    }

    companion object {
        /** About half of the time that Android gives a receiver at least. */
        private const val UNLOCKS_WITHIN_MILLIS = 5_000L
        private const val LOOKS_EVERY_MILLIS = 100L

        private const val RULE = "rule"
        private const val INDEX = "index"
        private const val CARD_TOMORROW = "CARD_TOMORROW"
        private const val CARD = "card"
        private const val CLOSING_DAY = "closing_day"

        /** Brings the bill of a card back on the next day. */
        fun tomorrowIntent(context: Context, cardId: String, closingDay: Long): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ReminderActionReceiver::class.java)
                    .setAction(CARD_TOMORROW)
                    .setData(Uri.fromParts("card", "$cardId/$closingDay", null))
                    .putExtra(CARD, cardId)
                    .putExtra(CLOSING_DAY, closingDay),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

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
