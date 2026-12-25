package com.youssefsolh.personalwallet.data.reminders

import android.util.Log
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import dagger.Lazy
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Does what was tapped in a notification. */
class ReminderAnswers @Inject constructor(
    private val userPreferences: UserPreferences,
    private val answerBill: Lazy<AnswerBillUseCase>,
    private val recurringRepository: Lazy<RecurringTransactionRepository>,
    private val planner: ReminderPlanner,
    private val notifier: ReminderNotifier,
    private val choreSignal: ChoreSignal,
    private val widgetUpdater: BalanceWidgetUpdater,
    private val alerts: AlertStore
) {
    /** The bill of a card comes back tomorrow, with the other reminders of that day. Nothing about the money changes. */
    suspend fun putOffCard(cardId: String, closingDay: Long, now: Long = System.currentTimeMillis()) {
        alerts.putOff(listOf(Reminder.CardBill.keyOf(cardId, closingDay)), LocalDays.number(now) + 1)
        notifier.removeCard(cardId)
    }

    suspend fun answer(action: ReminderAction, ruleId: String, index: Int, now: Long = System.currentTimeMillis()) {
        // The notification is from before app lock was switched on. Nothing may be changed without
        // unlocking, so one that opens the app takes its place
        if (userPreferences.appLockEnabled.first()) {
            notifier.removeAll()
            val rule = recurringRepository.get().getById(ruleId) ?: return
            val daysLeft = LocalDays.number(rule.nextDate) - LocalDays.number(now)
            notifier.show(listOf(Reminder.Bill(rule, rule.nextIndex, rule.nextDate, daysLeft.toInt())))
            return
        }
        when (action) {
            ReminderAction.LATER -> {
                planner.remindLater(ruleId, index, now)
                notifier.removeBill(ruleId)
            }

            ReminderAction.ADD -> answerBill.get().add(ruleId, index, now)
                .onSuccess { isAdded ->
                    // Also when it had been answered before: then there is nothing left to say
                    notifier.removeBill(ruleId)
                    if (isAdded) {
                        choreSignal.onFinished()
                        widgetUpdater.update()
                    }
                }
                .onFailure { e ->
                    Log.w("ReminderAnswers", "Adding a bill from its notification failed", e)
                    recurringRepository.get().getById(ruleId)?.let { notifier.showBillFailed(it) }
                }
        }
    }
}
