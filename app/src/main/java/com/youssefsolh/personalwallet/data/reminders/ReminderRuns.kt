package com.youssefsolh.personalwallet.data.reminders

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.util.Log
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.shortfall.TellShortfallsUseCase
import com.youssefsolh.personalwallet.domain.subscriptions.TellTrialsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetRemindersUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveAlertsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.usecase.TellLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.WasAnythingEnteredUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReminderTimes
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * What happens at the planned times, whether the app is open or not. Each of these can run at any
 * moment and more than once: what was done for a day is not done again.
 */
class ReminderRuns @Inject constructor(
    private val setUp: SetUpUseCase,
    private val store: ReminderStore,
    private val recurringRepository: RecurringTransactionRepository,
    private val addDueTransactions: AddDueTransactionsUseCase,
    private val getReminders: GetRemindersUseCase,
    private val wasAnythingEntered: WasAnythingEnteredUseCase,
    private val observeAlerts: ObserveAlertsUseCase,
    private val tellLowBalances: TellLowBalancesUseCase,
    private val tellShortfalls: TellShortfallsUseCase,
    private val tellTrials: TellTrialsUseCase,
    private val notifier: ReminderNotifier,
    private val choreSignal: ChoreSignal,
    private val widgetUpdater: BalanceWidgetUpdater
) {
    /** Whether somebody is looking at the app right now. Tests set it. */
    internal var isAppInFront: () -> Boolean = {
        RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /** Adds what is due, and mentions bills, debts and the bills of cards. */
    suspend fun daily(now: Long) {
        if (setUp.isNeeded()) return
        val settings = store.settings.first()
        val added = mutableListOf<Transaction>()
        val adding = addDueTransactions(now) { added += it }
        if (added.isNotEmpty()) {
            // None of this may keep the reminders away
            resultOf {
                choreSignal.onFinished()
                widgetUpdater.update()
            }.onFailure { Log.w("ReminderRuns", "The widgets could not be updated", it) }
            // Who has the app open sees it there
            resultOf { if (settings.added && !isAppInFront()) notifier.showAdded(added) }
                .onFailure { Log.w("ReminderRuns", "Telling what was added failed", it) }
        }

        val today = LocalDays.number(now)
        val lastRun = store.lastDailyRun()
        val lastTold = store.lastTold() ?: lastRun
        if (!ReminderTimes.wasDoneOn(today, lastTold)) {
            if (notifier.isAllowed()) {
                val reminders = getReminders(now, lastTold, settings).getOrThrow()
                // It is told of again when a restore has replaced the data since. Nobody needs to hear the same twice
                val told = resultOf { store.toldOn(today) }.getOrDefault(emptySet())
                notifier.show(reminders, silent = reminders.filterTo(mutableSetOf()) { it.content in told })
                store.setLastTold(today)
                resultOf { store.setToldOn(today, told + reminders.map { it.content }) }
                    .onFailure { Log.w("ReminderRuns", "What was told could not be noted down", it) }
                resultOf { tellLowBalances(settings.lowBalance) { notifier.showLowBalances(it) } }
                    .onFailure { Log.w("ReminderRuns", "Looking for low balances failed", it) }
                resultOf { tellShortfalls(now, settings.runsShort) { notifier.showRunsShort(it) } }
                    .onFailure { Log.w("ReminderRuns", "Looking for what runs short failed", it) }
                resultOf { tellTrials(now, settings.bills) { notifier.showTrials(it) } }
                    .onFailure { Log.w("ReminderRuns", "Looking for free trials failed", it) }
            } else if (store.lastTold() == null) {
                // From here on the days that nobody was told of count
                store.setLastTold(lastRun?.takeIf { it < today } ?: (today - 1))
            }
        }
        if (!ReminderTimes.wasDoneOn(today, lastRun)) {
            store.setLastDailyRun(today)
            resultOf { observeAlerts.tidyUp(now) }.onFailure { Log.w("ReminderRuns", "Tidying up the alerts failed", it) }
        }
        // Only now, so that a rule that can not be added does not keep the reminders away
        adding.onFailure { throw it }
    }

    /** Asks whether there is anything to write down, when nothing was. */
    suspend fun evening(now: Long) {
        val settings = store.settings.first()
        val today = LocalDays.number(now)
        if (!settings.evening || !ReminderTimes.isEveningNow(now, settings.eveningTime)) return
        if (ReminderTimes.wasDoneOn(today, store.lastEvening()) || setUp.isNeeded()) return
        if (!isAppInFront() && !wasAnythingEntered(now).getOrThrow()) notifier.showEvening()
        store.setLastEvening(today)
    }

    /** Mentions a bill again that was put off, unless it has been answered since. */
    suspend fun later(ruleId: String, index: Int, now: Long) {
        if (!store.settings.first().bills || setUp.isNeeded()) return
        val rule = recurringRepository.getById(ruleId) ?: return
        if (rule.nextIndex != index || rule.isPaused || rule.hasEnded || !rule.asksFirst) return
        val daysLeft = LocalDays.number(rule.nextDate) - LocalDays.number(now)
        notifier.show(listOf(Reminder.Bill(rule, index, rule.nextDate, daysLeft.toInt())))
    }
}
