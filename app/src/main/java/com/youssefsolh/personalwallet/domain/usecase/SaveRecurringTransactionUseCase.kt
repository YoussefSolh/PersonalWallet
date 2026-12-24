package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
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
    suspend fun create(rule: RecurringTransaction): Result<Unit> = resultOf {
        requireRate(rule)
        recurringRepository.insert(rule)
    }

    /** With [keepSchedule] the rule goes on counting from its first date; without, it starts anew at its start date. */
    suspend fun update(rule: RecurringTransaction, keepSchedule: Boolean, now: Long): Result<Unit> = resultOf {
        requireRate(rule)
        transactionRunner.runInTransaction {
            val stored = recurringRepository.getById(rule.id)
                ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND, "This rule no longer exists")
            recurringRepository.update(
                when {
                    !keepSchedule -> rule.copy(nextIndex = 0)

                    // Dates that went by while the rule was paused are left out rather than caught up on
                    stored.isPaused && !rule.isPaused -> rule.copy(
                        startDate = stored.startDate,
                        nextIndex = Recurrence.firstIndexAfter(now, stored.startDate, stored.frequency, stored.nextIndex)
                    )

                    else -> rule.copy(startDate = stored.startDate, nextIndex = stored.nextIndex)
                }
            )
        }
    }

    /** Works out what would arrive today, which fails without a rate. */
    private suspend fun requireRate(rule: RecurringTransaction) {
        balanceUpdater.withDestinationAmount(
            Transaction(
                id = rule.id,
                amount = rule.amount,
                type = rule.type,
                description = rule.description,
                categoryId = rule.categoryId,
                fromWalletId = rule.fromWalletId,
                toWalletId = rule.toWalletId
            )
        )
    }
}
