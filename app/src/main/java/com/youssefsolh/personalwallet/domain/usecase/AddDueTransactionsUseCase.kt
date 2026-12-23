package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject

/**
 * Adds the transactions of recurring rules that have come due, one for every date passed
 * since the last time. Runs when the app comes to the front.
 *
 * Adding a transaction and counting it on its rule happen together or not at all, and the
 * rule is read again each time, so running this twice at once cannot add anything twice.
 */
class AddDueTransactionsUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    /**
     * Returns how many transactions were added, or the first failure. A rule that fails
     * does not keep the others from being dealt with.
     */
    suspend operator fun invoke(now: Long): Result<Int> = resultOf {
        var added = 0
        var failure: Throwable? = null
        for (rule in recurringRepository.getAll().first()) {
            resultOf { while (added < MAX_PER_RUN && addNext(rule.id, now)) added++ }
                .onFailure { failure = failure ?: it }
        }
        failure?.let { throw it }
        added
    }

    /** Adds the next transaction of the rule if it is due. */
    private suspend fun addNext(ruleId: String, now: Long): Boolean = transactionRunner.runInTransaction {
        val rule = recurringRepository.getById(ruleId)
        if (rule == null || rule.isPaused || rule.nextDate > now) return@runInTransaction false

        if (!walletsExist(rule)) {
            // Nowhere to book it. The rule stays, so the user can give it another wallet
            recurringRepository.update(rule.copy(isPaused = true, updatedAt = now))
            return@runInTransaction false
        }
        addTransactionUseCase(
            Transaction(
                id = UUID.randomUUID().toString(),
                amount = rule.amount,
                type = rule.type,
                description = rule.description,
                categoryId = rule.categoryId,
                fromWalletId = rule.fromWalletId,
                toWalletId = rule.toWalletId,
                timestamp = rule.nextDate,
                createdAt = now,
                updatedAt = now
            )
        ).getOrThrow()
        recurringRepository.update(rule.copy(nextIndex = rule.nextIndex + 1, updatedAt = now))
        true
    }

    private suspend fun walletsExist(rule: RecurringTransaction): Boolean =
        listOfNotNull(rule.fromWalletId, rule.toWalletId).all { walletRepository.getWalletById(it) != null }

    private companion object {
        /** A daily rule nobody opened the app for in years; the rest follows next time. */
        const val MAX_PER_RUN = 1_000
    }
}
