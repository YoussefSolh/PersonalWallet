package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.toTransaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionRules
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.withSoundInstalments
import javax.inject.Inject

/**
 * Saves the form of a recurring transaction.
 *
 * How far a rule has got is read again when saving. The app may have added a transaction
 * for it while the form was open, and going by what the form saw would add that one twice.
 *
 * A transfer between two currencies needs an exchange rate: later, when the app adds it by
 * itself, nobody is there to say what arrived.
 */
class SaveRecurringTransactionUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val transactionRunner: TransactionRunner,
    private val balanceUpdater: WalletBalanceUpdater
) {
    /** With [times] the rule runs so often in all, otherwise until its last day, or for good. */
    suspend fun create(
        rule: RecurringTransaction,
        now: Long = System.currentTimeMillis(),
        times: Int? = null
    ): Result<Unit> = resultOf {
        requireRate(rule)
        val schedule = RuleSchedule(rule.startDate, rule.frequency)
        recurringRepository.insert(rule.on(schedule, times).copy(nextIndex = firstIndex(rule, schedule, now)))
    }

    /**
     * With [keepSchedule] the rule goes on counting from its first date; without, its start date is
     * the next one. [isDateKept] says that nobody chose that date: it is what the form showed as the
     * next one, and the app may have got further since.
     *
     * The number of [times] includes those that are over. A date that was skipped was one of them, but
     * not the dates of a pause: they are made up for at the end.
     *
     * Another amount of a subscription is its new price, and what it cost before is noted, unless [isSameCurrency] is false.
     */
    suspend fun update(
        rule: RecurringTransaction,
        keepSchedule: Boolean,
        now: Long,
        times: Int? = null,
        isDateKept: Boolean = false,
        isSameCurrency: Boolean = true
    ): Result<Unit> = resultOf {
        requireRate(rule)
        transactionRunner.runInTransaction {
            val stored = recurringRepository.getById(rule.id)
                ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND, "This rule no longer exists")
            val schedule = when {
                !keepSchedule -> {
                    val anew = RuleSchedule(rule.startDate, rule.frequency, done = if (isDateKept) firstIndexSince(stored, rule) else 0)
                    // Without an end nobody is interested in how many there were
                    if (times == null && rule.endDate == null) {
                        anew
                    } else {
                        RuleSchedule.goingOnWith(anew.next, rule.frequency, done = stored.nextIndex)
                    }
                }

                // Dates that went by while the rule was paused, or after its end, are left out
                // rather than caught up on. One that stays ended stays as it is
                (stored.isPaused || stored.hasEnded) && !rule.isPaused && (times == null || times > stored.nextIndex) -> {
                    val next = Recurrence.firstIndexAfter(now, stored.startDate, stored.frequency, stored.nextIndex)
                    if (times == null || next == stored.nextIndex) {
                        RuleSchedule(stored.startDate, stored.frequency, next)
                    } else {
                        RuleSchedule.goingOnWith(stored.dateOf(next), stored.frequency, done = stored.nextIndex)
                    }
                }

                else -> RuleSchedule(stored.startDate, stored.frequency, stored.nextIndex)
            }
            val changed = rule.on(schedule, times).let { if (keepSchedule) it else it.copy(nextIndex = firstIndex(rule, schedule, now)) }
            recurringRepository.update(if (isSameCurrency) changed.withPriceOf(stored) else changed)
        }
    }

    /** What the subscription cost before. The new price holds from the next date on. */
    private fun RecurringTransaction.withPriceOf(stored: RecurringTransaction): RecurringTransaction {
        if (!isSubscription || !stored.isSubscription) return this
        val priced = SubscriptionRules.withPrice(stored, amount, stored.nextIndex)
        val isNew = amount.compareTo(stored.amount) != 0
        return copy(
            previousAmount = priced.previousAmount,
            // The form may have moved the next date
            amountChangedOn = if (isNew && priced.amountChangedOn != null) LocalDays.number(nextDate) else priced.amountChangedOn
        )
    }

    private fun RecurringTransaction.on(schedule: RuleSchedule, times: Int?): RecurringTransaction {
        val planned = copy(
            startDate = schedule.start,
            nextIndex = schedule.done,
            endDate = times?.let(schedule::lastOf) ?: endDate,
            // Of a purchase in instalments, only what is still counted from here on
            instalmentTotal = instalmentTotal?.minus(amount * schedule.doneBefore.toBigDecimal())
        ).withSoundInstalments()
        // The user has picked a day that happens to be one of the dates: a moment beside it, it stays one, see runsNumberOfTimes
        return if (times == null && planned.runsNumberOfTimes) planned.copy(endDate = planned.endDate?.xor(1L)) else planned
    }

    /**
     * An entry the app adds by itself starts with its first date, even one long ago. A bill has to be
     * answered date by date, so it starts with the last one that has come.
     */
    private fun firstIndex(rule: RecurringTransaction, schedule: RuleSchedule, now: Long): Int =
        if (rule.asksFirst) {
            val today = LocalDays.end(LocalDays.number(now))
            (Recurrence.firstIndexAfter(today, schedule.start, schedule.frequency, schedule.done) - 1).coerceAtLeast(schedule.done)
        } else {
            schedule.done
        }

    /** The first date of [rule] after the last one that [stored] has dealt with. */
    private fun firstIndexSince(stored: RecurringTransaction, rule: RecurringTransaction): Int =
        if (stored.nextIndex == 0) {
            0
        } else {
            Recurrence.firstIndexAfter(stored.dateOf(stored.nextIndex - 1), rule.startDate, rule.frequency, from = 0)
        }

    /** Works out what would arrive today, which fails without a rate. */
    private suspend fun requireRate(rule: RecurringTransaction) {
        balanceUpdater.withDestinationAmount(rule.toTransaction(now = rule.updatedAt))
    }
}
