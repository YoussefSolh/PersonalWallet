package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.toTransaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.resultOf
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
    suspend fun create(rule: RecurringTransaction, now: Long = System.currentTimeMillis()): Result<Unit> = resultOf {
        requireRate(rule)
        recurringRepository.insert(rule.copy(nextIndex = firstIndex(rule, now)))
    }

    /**
     * With [keepSchedule] the rule goes on counting from its first date; without, it starts anew at its
     * start date. [isDateKept] says that nobody chose that date: it is what the form showed as the next one.
     */
    suspend fun update(
        rule: RecurringTransaction,
        keepSchedule: Boolean,
        now: Long,
        isDateKept: Boolean = false
    ): Result<Unit> = resultOf {
        requireRate(rule)
        transactionRunner.runInTransaction {
            val stored = recurringRepository.getById(rule.id)
                ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND, "This rule no longer exists")
            recurringRepository.update(
                when {
                    !keepSchedule -> rule.copy(
                        nextIndex = maxOf(firstIndex(rule, now), if (isDateKept) firstIndexSince(stored, rule) else 0)
                    )

                    // Dates that went by while the rule was paused, or after its end, are left out
                    // rather than caught up on
                    (stored.isPaused || stored.hasEnded) && !rule.isPaused -> rule.copy(
                        startDate = stored.startDate,
                        nextIndex = Recurrence.firstIndexAfter(now, stored.startDate, stored.frequency, stored.nextIndex)
                    )

                    else -> rule.copy(startDate = stored.startDate, nextIndex = stored.nextIndex)
                }
            )
        }
    }

    /**
     * An entry the app adds by itself starts with its first date, even one long ago. A bill has to be
     * answered date by date, so it starts with the last one that has come.
     */
    private fun firstIndex(rule: RecurringTransaction, now: Long): Int =
        if (rule.asksFirst) {
            (Recurrence.firstIndexAfter(LocalDays.end(LocalDays.number(now)), rule.startDate, rule.frequency, from = 0) - 1)
                .coerceAtLeast(0)
        } else {
            0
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
