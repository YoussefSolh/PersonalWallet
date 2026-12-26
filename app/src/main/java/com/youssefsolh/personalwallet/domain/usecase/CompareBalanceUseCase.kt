package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.balanceAdjustment
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

/** What the ticks in a wallet come to. */
data class TickedBalance(
    val wallet: Wallet,
    /**
     * What the wallet started with and everything that is ticked. Once all that can be found at the
     * bank is ticked, the bank has just as much.
     */
    val amount: BigDecimal,
    /** The same if everything up to today were ticked. */
    val withAll: BigDecimal,
    val tickedCount: Int,
    /** How many up to today are not ticked. */
    val openCount: Int
) {
    /** What the comparison with [bank] comes to: the balance at the bank, or the cash that was counted. */
    fun compareWith(bank: BigDecimal): Comparison = when {
        bank.compareTo(amount) == 0 -> Comparison.Match
        bank.compareTo(withAll) == 0 -> Comparison.SameBalance
        else -> Comparison.Difference(bank - amount)
    }
}

sealed interface Comparison {
    /** Nothing is missing here, and nothing is ticked that the bank does not know. */
    data object Match : Comparison

    /** Both balances are the same, only the ticks are missing. */
    data object SameBalance : Comparison

    /** How much more there is at the bank than what is ticked, below zero when there is less. */
    data class Difference(val amount: BigDecimal) : Comparison
}

/**
 * Compares a wallet with the bank, or with the cash that was counted: the user ticks what they find
 * there, and what is left over is what is missing here or not there yet.
 *
 * A transfer is one entry with two wallets, and has one tick for both. Found on one side it did
 * take place, so on the other side there is nothing left to look for.
 */
class CompareBalanceUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val listTransactions: ListTransactionsUseCase,
    private val sumTransactions: SumTransactionsUseCase,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val transactionRunner: TransactionRunner,
    private val debtRepository: PersonDebtRepository
) {
    /** Follows every change. Null when the wallet does not exist. */
    suspend fun observe(walletId: String, now: Long): Flow<TickedBalance?> = combine(
        walletRepository.getAllWallets(),
        // All in one reading: with a query for each sum, a tick would count in one of them before the other
        transactionRepository.amounts(TransactionFilter(walletId = walletId))
    ) { wallets, amounts ->
        wallets.firstOrNull { it.id == walletId }?.let { wallet ->
            val (found, others) = amounts.partition { it.isChecked }
            val ticked = sumTransactions.addUp(found, wallet)
            val open = sumTransactions.addUp(others.filter { it.timestamp <= endOfToday(now) }, wallet)
            val amount = wallet.openingBalance + ticked.moneyIn - ticked.moneyOut
            TickedBalance(
                wallet = wallet,
                amount = amount,
                withAll = amount + open.moneyIn - open.moneyOut,
                tickedCount = ticked.count,
                openCount = open.count
            )
        }
    }

    /** The bank can't have anything that is dated after today. */
    private fun endOfToday(now: Long): Long = LocalDays.end(LocalDays.number(now))

    suspend fun tick(transactionId: String, isFound: Boolean): Result<Unit> =
        resultOf {
            transactionRunner.runInTransaction {
                // At the bank a bill is one line, with all that was lent to friends
                val lent = debtRepository.getOfExpense(transactionId).mapNotNull { it.debt.transactionId }
                transactionRepository.setChecked(listOf(transactionId) + lent, isFound)
            }
        }

    /** Ticks everything up to today, and returns what was not ticked before, for [untick]. */
    suspend fun tickAll(walletId: String, now: Long): Result<List<String>> = resultOf {
        transactionRunner.runInTransaction {
            val untilToday = TransactionFilter(walletId = walletId, isChecked = false, end = endOfToday(now))
            val open = transactionRepository.search(untilToday).first().map { it.id }
            transactionRepository.setChecked(open, isChecked = true)
            open
        }
    }

    suspend fun untick(transactionIds: List<String>): Result<Unit> = resultOf {
        transactionRunner.runInTransaction { transactionRepository.setChecked(transactionIds, isChecked = false) }
    }

    /**
     * The newest entry of the last weeks that is just as much as the [difference]. Either it is not
     * ticked but at the bank, or it is ticked and not there yet: a transfer can take days to arrive.
     */
    suspend fun findSuspect(walletId: String, difference: BigDecimal, now: Long): ListedTransaction? {
        val today = LocalDays.number(now)
        val lately = TransactionFilter(
            walletId = walletId, start = LocalDays.start(today - DAYS_TO_SEARCH), end = LocalDays.end(today)
        )
        return listTransactions(lately).first().rows.firstOrNull { row ->
            // A tick more would bring it nearer by the amount, a tick less by the opposite
            val isPlus = row.item.isIncoming != row.item.transaction.isChecked
            (if (isPlus) row.amount else row.amount.negate()).compareTo(difference) == 0
        }
    }

    /**
     * Books the [difference] as a balance adjustment, which is ticked: the bank has it already. It is the difference to
     * the ticked balance [seen] on the screen. When that is another one by now, a second tap was quicker than the
     * screen, and nothing is booked: then this returns null.
     */
    suspend fun adjust(walletId: String, difference: BigDecimal, seen: BigDecimal, now: Long): Result<Transaction?> = resultOf {
        transactionRunner.runInTransaction {
            val current = observe(walletId, now).first()?.amount
            if (current == null || current.compareTo(seen) != 0) return@runInTransaction null
            balanceAdjustment(walletId, difference).copy(isChecked = true).also { addTransactionUseCase(it).getOrThrow() }
        }
    }

    private companion object {
        const val DAYS_TO_SEARCH = 92
    }
}
