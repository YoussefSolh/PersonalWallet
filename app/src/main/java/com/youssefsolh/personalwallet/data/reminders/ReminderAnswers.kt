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
        if (isFromBeforeAppLock()) return
        alerts.putOff(listOf(Reminder.CardBill.keyOf(cardId, closingDay)), LocalDays.number(now) + 1)
        notifier.removeCard(cardId)
    }

    suspend fun answer(action: ReminderAction, ruleId: String, index: Int, now: Long = System.currentTimeMillis()) {
        if (isFromBeforeAppLock()) return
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

    /** For "Add" on a phone that stays locked: a notification that says so and opens the bill takes the place of the one that was tapped. */
    suspend fun addInTheApp(ruleId: String, index: Int) {
        if (isFromBeforeAppLock()) return
        val rule = recurringRepository.get().getById(ruleId)
        if (rule != null && rule.nextIndex == index) notifier.showBillFailed(rule, wasLocked = true) else notifier.removeBill(ruleId)
    }

    /**
     * While app lock is on nothing may be changed without unlocking the app, and its notifications have no button that does.
     * So this one is older, and ones that open the app take the place of all.
     */
    private suspend fun isFromBeforeAppLock(): Boolean {
        val isLocked = userPreferences.appLockEnabled.first()
        if (isLocked) notifier.coverNames()
        return isLocked
    }
}
