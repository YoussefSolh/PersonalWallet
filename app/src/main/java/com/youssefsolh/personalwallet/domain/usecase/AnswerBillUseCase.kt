package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.toTransaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionRules
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

/**
 * The user's answer to a bill that is due: add it, or leave it out this time.
 *
 * An answer is for one date of the rule, by its number. When that date has been dealt with
 * already, because the notification and the app were both answered or a button was tapped twice,
 * nothing happens and the result is false.
 */
class AnswerBillUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val transactionRunner: TransactionRunner,
    private val owner: RuleOwner = RuleOwner.None
) {
    /**
     * Adds the transaction, with the usual amount unless another [amount] is given, on the day the
     * bill was due unless another [date] is given. One that is paid early counts from today.
     * [onAdded] is told the transaction. A payment that belongs to a loan is booked there. A subscription costs the same
     * each time, so another amount is its new price.
     */
    suspend fun add(
        ruleId: String,
        index: Int,
        now: Long,
        amount: BigDecimal? = null,
        date: Long? = null,
        onAdded: (Transaction) -> Unit = {}
    ): Result<Boolean> = answer(ruleId, index, now) { rule ->
        if (listOfNotNull(rule.fromWalletId, rule.toWalletId).any { walletRepository.getWalletById(it) == null }) {
            throw DomainException(DomainError.WALLET_NOT_FOUND, "A wallet of this bill no longer exists")
        }
        val paid = amount ?: rule.nextAmount
        val day = date ?: minOf(rule.nextDate, now)
        val transaction = if (owner.owns(rule)) owner.book(rule, paid, day, now) else addTransactionUseCase.next(rule, rule.toTransaction(now, paid, day))
        onAdded(transaction)
        if (amount != null && rule.isSubscription) SubscriptionRules.withPrice(rule, amount, index) else rule
    }

    suspend fun skip(ruleId: String, index: Int, now: Long): Result<Boolean> = answer(ruleId, index, now) { it }

    /** Takes back [skip], unless the bill has been answered again since. */
    suspend fun undoSkip(ruleId: String, index: Int, now: Long): Result<Boolean> = resultOf {
        transactionRunner.runInTransaction {
            val rule = recurringRepository.getById(ruleId)
            if (rule == null || rule.nextIndex != index + 1) return@runInTransaction false
            move(rule.copy(nextIndex = index, updatedAt = now))
            true
        }
    }

    /** What an answer does, which returns the rule as it is from then on, and counting it on the rule happen together or not at all. */
    private suspend fun answer(
        ruleId: String,
        index: Int,
        now: Long,
        act: suspend (RecurringTransaction) -> RecurringTransaction
    ): Result<Boolean> = resultOf {
        transactionRunner.runInTransaction {
            val rule = recurringRepository.getById(ruleId)
            if (rule == null || rule.nextIndex != index || rule.isPaused || rule.hasEnded) return@runInTransaction false
            move(act(rule).copy(nextIndex = index + 1, updatedAt = now))
            true
        }
    }

    private suspend fun move(rule: RecurringTransaction) {
        recurringRepository.update(rule)
        if (owner.owns(rule)) owner.onMoved(rule, rule.updatedAt)
    }
}
