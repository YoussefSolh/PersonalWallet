package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/**
 * What the user can say about a subscription without its form. Each returns the rule before and after, for [undo]. Nothing
 * that was booked changes.
 */
class ChangeSubscriptionUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val transactionRunner: TransactionRunner
) {
    class Change(val before: RecurringTransaction, val after: RecurringTransaction)

    /** It is one. Only the user says so. */
    suspend fun mark(ruleId: String, now: Long): Result<Change> = change(ruleId) { it.copy(isSubscription = true, updatedAt = now) }

    /** The user has cancelled it. */
    suspend fun end(ruleId: String, now: Long): Result<Change> = change(ruleId) { SubscriptionRules.ended(it, now) }

    /** What was paid last is the price from now on. */
    suspend fun usePrice(ruleId: String, price: Subscription.OtherPrice, now: Long): Result<Change> =
        change(ruleId) { SubscriptionRules.withPrice(it, price.amount, price.index).copy(updatedAt = now) }

    /** Takes back what [change] has set, and nothing else: the app may have booked a date since. False when the rule was changed again. */
    suspend fun undo(change: Change): Result<Boolean> = resultOf {
        transactionRunner.runInTransaction {
            val rule = recurringRepository.getById(change.after.id)
            if (rule == null || rule.said != change.after.said) return@runInTransaction false
            recurringRepository.update(
                with(change.before) {
                    rule.copy(
                        isSubscription = isSubscription, endDate = endDate, amount = amount,
                        previousAmount = previousAmount, amountChangedOn = amountChangedOn
                    )
                }
            )
            true
        }
    }

    private val RecurringTransaction.said get() = listOf(isSubscription, endDate, amount, previousAmount, amountChangedOn)

    private suspend fun change(ruleId: String, change: (RecurringTransaction) -> RecurringTransaction): Result<Change> = resultOf {
        transactionRunner.runInTransaction {
            val rule = recurringRepository.getById(ruleId) ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND, "This rule no longer exists")
            Change(rule, change(rule)).also { recurringRepository.update(it.after) }
        }
    }
}
