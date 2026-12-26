package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.toTransaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.Instalments
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.util.UUID
import javax.inject.Inject

/** What was written down for a purchase in instalments: how it goes on, and those that have come already. */
data class SavedInstalments(val rule: RecurringTransaction, val booked: List<Transaction>)

/** The rest of a purchase was paid at once. [before] is how the instalments stood until then. */
data class PaidOff(val before: RecurringTransaction, val transaction: Transaction)

/**
 * A purchase that is paid in instalments: a recurring expense that runs a number of times and knows
 * what it costs altogether. Each instalment is an expense of its month, as it is on the bill.
 */
class InstalmentsUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val transactionRepository: TransactionRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    /**
     * Writes down [purchase], an expense with its whole price, in [months] parts. The first one is on the day
     * it was bought and keeps the id of [purchase], and with it the photos. When that was some months
     * ago, the ones since then are written down as well.
     */
    suspend fun buy(purchase: Transaction, months: Int, decimals: Int, now: Long): Result<SavedInstalments> = resultOf {
        val parts = requireNotNull(Instalments.of(purchase.amount.requireStorable(), months, decimals)) { "Too little for so many months" }
        val rule = RecurringTransaction(
            id = UUID.randomUUID().toString(),
            amount = parts.each,
            type = purchase.type,
            description = purchase.description,
            categoryId = purchase.categoryId,
            fromWalletId = purchase.fromWalletId,
            toWalletId = null,
            frequency = RecurrenceFrequency.MONTHLY,
            startDate = purchase.timestamp,
            createdAt = now,
            updatedAt = now,
            endDate = RuleSchedule(purchase.timestamp, RecurrenceFrequency.MONTHLY).lastOf(months),
            instalmentTotal = purchase.amount,
            debitCardId = purchase.debitCardId
        )
        transactionRunner.runInTransaction {
            val booked = mutableListOf<Transaction>()
            var next = rule
            do {
                // A recurring transaction is in one category, so its first part is as well
                val part = if (booked.isEmpty()) purchase.copy(amount = parts.each, parts = emptyList()) else next.toTransaction(now).copy(tags = purchase.tags)
                addTransactionUseCase(part).getOrThrow()
                booked += part
                next = next.copy(nextIndex = next.nextIndex + 1)
            } while (next.isDue(now))
            recurringRepository.insert(next)
            SavedInstalments(next, booked)
        }
    }

    /** Takes back [buy], unless another instalment has come or something was changed since. */
    suspend fun undoBuy(saved: SavedInstalments): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            requireUnchanged(saved.rule)
            recurringRepository.delete(saved.rule.id)
            saved.booked.forEach { delete(it) }
        }
    }

    /** Pays all that is still to come with one expense of today. Null when nothing is. */
    suspend fun payOff(ruleId: String, now: Long): Result<PaidOff?> = resultOf {
        transactionRunner.runInTransaction {
            val rule = recurringRepository.getById(ruleId)
            val rest = rule?.takeIf { it.instalmentTotal != null }?.amountToCome?.takeIf { it.signum() > 0 }
            if (rule == null || rest == null) return@runInTransaction null
            val transaction = addTransactionUseCase.next(rule, rule.toTransaction(now, amount = rest, date = now))
            recurringRepository.update(rule.copy(nextIndex = checkNotNull(rule.times), updatedAt = now))
            PaidOff(rule, transaction)
        }
    }

    /** Takes back [payOff]: the instalments go on as before. */
    suspend fun undoPayOff(paid: PaidOff, now: Long): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            requireUnchanged(paid.before.copy(nextIndex = checkNotNull(paid.before.times)))
            recurringRepository.update(paid.before.copy(updatedAt = now))
            delete(paid.transaction)
        }
    }

    private suspend fun requireUnchanged(rule: RecurringTransaction) {
        val stored = recurringRepository.getById(rule.id)
        if (stored?.copy(updatedAt = rule.updatedAt)?.meaning() != rule.meaning()) {
            throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "The instalments have gone on since")
        }
    }

    /** Numbers may come back from the database with other zeros at the end. */
    private fun RecurringTransaction.meaning() =
        copy(amount = amount.stripTrailingZeros(), instalmentTotal = instalmentTotal?.stripTrailingZeros())

    /** One that the user has deleted already needs nothing more. */
    private suspend fun delete(transaction: Transaction) {
        transactionRepository.getTransactionById(transaction.id)?.let { deleteTransactionUseCase(it).getOrThrow() }
    }
}
