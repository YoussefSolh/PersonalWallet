package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.circles.toldOn
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReminderTimes
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * The bills and debts to mention today. Each is mentioned on the day it is due and, if the user
 * wants that, some days before; a debt once more on the day after, when it was not paid. The bills of cards have a plan
 * of their own, see [CardRemindersUseCase]. Savings circles go with the bills: a payment into one is due just like a bill.
 */
class GetRemindersUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val cardReminders: CardRemindersUseCase,
    private val circleRepository: CircleRepository
) {
    /**
     * [lastRun] is the day on which reminders were given last. What belonged to the days since
     * then, on which the phone was off, is made up for; what was before is not repeated.
     */
    suspend operator fun invoke(now: Long, lastRun: Long?, settings: ReminderSettings): Result<List<Reminder>> = resultOf {
        val today = LocalDays.number(now)
        if (ReminderTimes.wasDoneOn(today, lastRun)) return@resultOf emptyList()
        // Without a last time, or after one that can not be true, only today counts
        val days = (lastRun?.takeIf { it < today } ?: (today - 1)) + 1..today
        val bills = if (settings.bills) recurringRepository.getAll().first() else emptyList()
        val circles = if (settings.bills) circleRepository.observeAll().first().map { it.book() } else emptyList()
        val debts = if (settings.debts) debtRepository.getAll().first() else emptyList()
        (
            bills.mapNotNull { bill(it, days, settings.daysBefore) } +
                debts.mapNotNull { debt(it, days, settings.daysBefore) } +
                cardReminders.notified(now, days) +
                circles.flatMap { book ->
                    book.toldOn(days, settings.daysBefore).map { Reminder.Circle(book, it, daysLeft = (it.day - days.last).toInt()) }
                }
            )
            .sortedBy { it.daysLeft ?: Int.MAX_VALUE }
    }

    private fun bill(rule: RecurringTransaction, days: LongRange, daysBefore: Int): Reminder.Bill? {
        if (!rule.asksFirst) return null
        val open = rule.openDates(until = LocalDays.start(days.last + daysBefore))
        if (open.none { (_, date) -> isMentioned(LocalDays.number(date), days, daysBefore) }) return null
        // They are answered one after the other, so it is about the oldest one
        val (index, date) = open.first()
        return Reminder.Bill(rule, index, date, daysLeft = (LocalDays.number(date) - days.last).toInt())
    }

    private fun debt(item: PersonDebtWithPayments, days: LongRange, daysBefore: Int): Reminder.Debt? {
        val date = item.debt.dueDate ?: return null
        val day = LocalDays.number(date)
        if (item.isSettled || !isMentioned(day, days, daysBefore) && day + 1 !in days) return null
        return Reminder.Debt(item, date, daysLeft = (day - days.last).toInt())
    }

    /** On its [day], or [daysBefore] when that is still to come. */
    private fun isMentioned(day: Long, days: LongRange, daysBefore: Int): Boolean =
        day in days || daysBefore > 0 && day > days.last && day - daysBefore in days
}
