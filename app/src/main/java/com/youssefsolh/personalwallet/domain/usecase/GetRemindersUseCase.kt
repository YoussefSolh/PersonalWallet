package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.util.CardStanding
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReminderTimes
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * The bills and debts to mention today. Each is mentioned on the day it is due and, if the user
 * wants that, some days before; a debt and the bill of a card once more on the day after, when it was not paid. Nobody
 * is reminded every day.
 */
class GetRemindersUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val observeCard: ObserveCardUseCase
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
        val debts = if (settings.debts) debtRepository.getAll().first() else emptyList()
        val cards = if (settings.cards) observeCard.standings(now) else emptyList()
        (
            bills.mapNotNull { bill(it, days, settings.daysBefore) } +
                debts.mapNotNull { debt(it, days, settings.daysBefore) } +
                cards.mapNotNull { (card, standing) -> card(card, standing, days, settings.daysBefore) }
            )
            .sortedBy { it.daysLeft }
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

    /** Only bills that were made: until then nobody knows how much it will be. They are mentioned as often as a debt. */
    private fun card(card: Wallet, standing: CardStanding, days: LongRange, daysBefore: Int): Reminder.CardBill? {
        val made = standing.bills.filter { it.closingDay <= days.last }
        val bill = made.lastOrNull { bill ->
            val due = bill.dueDay
            !bill.isPaid && due != null && (isMentioned(due, days, daysBefore) || due + 1 in days)
        } ?: return null
        val due = bill.dueDay ?: return null
        val open = made.filter { it.closingDay <= bill.closingDay }.fold(BigDecimal.ZERO) { sum, it -> sum + it.open }
        return Reminder.CardBill(card, open, date = LocalDays.start(due), daysLeft = (due - days.last).toInt())
    }

    /** On its [day], or [daysBefore] when that is still to come. */
    private fun isMentioned(day: Long, days: LongRange, daysBefore: Int): Boolean =
        day in days || daysBefore > 0 && day > days.last && day - daysBefore in days
}
