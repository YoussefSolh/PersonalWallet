package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.atRecordedRate
import com.youssefsolh.personalwallet.domain.util.canHaveDebitCards
import com.youssefsolh.personalwallet.domain.util.canReturnTo
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.isStorable
import com.youssefsolh.personalwallet.domain.util.requireStorable
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Applies or reverses a transaction's effect on wallet balances.
 *
 * Callers must run these inside a [com.youssefsolh.personalwallet.domain.repository.TransactionRunner]
 * so the read-modify-write of each balance is atomic with the transaction row change.
 */
class WalletBalanceUpdater @Inject constructor(
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository
) {

    /**
     * Returns [transaction] with [Transaction.destinationAmount] filled in for transfers,
     * converting between the two wallets' currencies at the current rates. Without a rate it
     * fails: then only the user knows what arrived.
     */
    suspend fun withDestinationAmount(transaction: Transaction): Transaction {
        if (transaction.type != TransactionType.TRANSFER || transaction.destinationAmount != null) {
            return transaction
        }
        val fromWallet = transaction.fromWalletId?.let { walletRepository.getWalletById(it) }
        val toWallet = transaction.toWalletId?.let { walletRepository.getWalletById(it) }
        // The source wallet may have been deleted since; the row remembers its currency
        val fromCode = fromWallet?.currency ?: transaction.originalCurrency
        if (toWallet == null || fromCode == toWallet.currency) {
            return transaction.copy(destinationAmount = transaction.amount)
        }
        val fromCurrency = currencyRepository.getCurrencyByCode(fromCode)
        val toCurrency = currencyRepository.getCurrencyByCode(toWallet.currency)
        val converted = toCurrency?.let { fromCurrency?.convert(transaction.amount, it) }
            // The same number in another currency would be another amount of money
            ?: throw DomainException(DomainError.NO_RATE_FOR_TRANSFER, "No rate from $fromCode to ${toWallet.currency}")
        return transaction.copy(destinationAmount = converted)
    }

    /**
     * Returns [transaction], a changed version of [stored] between the same wallets, with the
     * converted amounts that go with its new amount. It keeps the rate it was recorded at, which
     * may be the bank's rather than the app's.
     */
    suspend fun withRecordedRate(transaction: Transaction, stored: Transaction): Transaction = transaction.copy(
        destinationAmount = stored.destinationAmount?.let { credited ->
            val creditedIn = stored.toWalletId?.let { walletRepository.getWalletById(it) }?.currency
            atRecordedRate(transaction.amount, stored, credited, creditedIn)
        },
        originalCurrency = stored.originalCurrency,
        defaultCurrency = stored.defaultCurrency,
        exchangeRate = stored.exchangeRate,
        amountInDefaultCurrency = atRecordedRate(transaction.amount, stored, stored.amountInDefaultCurrency, stored.defaultCurrency)
    )

    /** [code] is the currency of [converted], null when the wallet it arrived in was deleted since. */
    private suspend fun atRecordedRate(amount: BigDecimal, stored: Transaction, converted: BigDecimal, code: String?): BigDecimal =
        stored.atRecordedRate(
            amount = amount,
            converted = converted,
            from = currencyRepository.getCurrencyByCode(stored.originalCurrency),
            to = code?.let { currencyRepository.getCurrencyByCode(it) },
            decimals = code?.let { decimalsOf(it) } ?: converted.scale().coerceAtLeast(0)
        )

    /** Whether [transaction] arrives in another currency than the one it leaves in, so that it has two amounts. */
    suspend fun isBetweenCurrencies(transaction: Transaction): Boolean {
        if (transaction.type != TransactionType.TRANSFER) return false
        val toWallet = transaction.toWalletId?.let { walletRepository.getWalletById(it) } ?: return false
        val fromWallet = transaction.fromWalletId?.let { walletRepository.getWalletById(it) }
        // The source wallet may have been deleted since; the row remembers its currency
        return (fromWallet?.currency ?: transaction.originalCurrency) != toWallet.currency
    }

    private suspend fun decimalsOf(code: String): Int =
        currencyRepository.getCurrencyByCode(code)?.decimals ?: CurrencyDecimals.of(code)

    /**
     * Fills in everything derived from the wallets and rates of the moment: the transfer's
     * credited amount and the currency record (wallet currency, default currency, rate,
     * and the amount in the default currency). Fails for income and spending in a savings goal:
     * what is saved would count as earned or spent. And without a wallet they would count in the
     * reports and in no balance. That is right only when somebody else has paid.
     */
    suspend fun prepare(transaction: Transaction): Transaction {
        if (transaction.type != TransactionType.TRANSFER) {
            if (listOfNotNull(transaction.fromWalletId, transaction.toWalletId).any { isSavingsGoal(it) }) {
                throw DomainException(DomainError.GOAL_TAKES_ONLY_TRANSFERS, "Not a transfer")
            }
            if (!transaction.isPaidByOthers && !hasWallet(transaction)) throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")
        }
        return withCurrencyStamp(withDestinationAmount(transaction))
    }

    private suspend fun isSavingsGoal(walletId: String): Boolean = walletRepository.getWalletById(walletId)?.isGoal == true

    /** Records the currency data for [transaction] at the current rates. */
    suspend fun withCurrencyStamp(transaction: Transaction): Transaction {
        val walletId = when (transaction.type) {
            TransactionType.INCOME -> transaction.toWalletId
            TransactionType.EXPENSE, TransactionType.TRANSFER -> transaction.fromWalletId
        }
        // The wallet may have been deleted since; the row remembers its currency
        val code = walletId?.let { walletRepository.getWalletById(it) }?.currency ?: transaction.originalCurrency
        val defaultCurrency = currencyRepository.getDefaultCurrencySync()
        val walletCurrency = currencyRepository.getCurrencyByCode(code)
        val inDefault = defaultCurrency?.let { walletCurrency?.convert(transaction.amount, it) }
        return transaction.copy(
            originalCurrency = code,
            defaultCurrency = defaultCurrency?.code ?: code,
            // Zero when there was no rate, so that nobody takes the amount for one in the default currency
            exchangeRate = if (inDefault == null || walletCurrency == null) BigDecimal.ZERO else walletCurrency.rateInUse,
            amountInDefaultCurrency = inDefault ?: BigDecimal.ZERO
        )
    }

    /** Whether there is a wallet that counts [transaction]. */
    suspend fun hasWallet(transaction: Transaction): Boolean =
        listOfNotNull(transaction.fromWalletId, transaction.toWalletId).any { walletRepository.getWalletById(it) != null }

    suspend fun canHaveDebitCards(walletId: String): Boolean = walletRepository.getWalletById(walletId)?.canHaveDebitCards == true

    /** Whether [transaction] can be put back the way it was stored, see [canReturnTo]. */
    suspend fun canReturn(transaction: Transaction): Boolean = transaction.canReturnTo(
        from = transaction.fromWalletId?.let { walletRepository.getWalletById(it) },
        to = transaction.toWalletId?.let { walletRepository.getWalletById(it) }
    )

    /**
     * Makes a [change] to the [transactions], and fails when it takes a savings goal below zero: there
     * can't be less than nothing in one. To be asked around the whole change, because on the way
     * there a balance may be anything. One that is below zero already, from a backup, may come nearer to it.
     */
    suspend fun <T> withoutOverdrawingGoals(vararg transactions: Transaction, change: suspend () -> T): T {
        val ids = transactions.flatMap { listOfNotNull(it.fromWalletId, it.toWalletId) }.distinct()
        val before = ids.mapNotNull { walletRepository.getWalletById(it) }.filter { it.isGoal }
        val result = change()
        for (goal in before) {
            val balance = walletRepository.getWalletById(goal.id)?.balance ?: continue
            if (balance.signum() < 0 && balance < goal.balance) throw DomainException(DomainError.MORE_THAN_IN_GOAL, "The goal would go below zero")
        }
        return result
    }

    suspend fun settleInterest(answered: AnsweredInterest) = walletRepository.settle(answered)
    suspend fun askForInterest(answered: AnsweredInterest) = walletRepository.ask(answered)

    suspend fun apply(transaction: Transaction) = adjust(transaction, sign = BigDecimal.ONE)

    suspend fun reverse(transaction: Transaction) = adjust(transaction, sign = BigDecimal.ONE.negate())

    private suspend fun adjust(transaction: Transaction, sign: BigDecimal) {
        when (transaction.type) {
            TransactionType.INCOME -> {
                transaction.toWalletId?.let { addToBalance(it, transaction.amount * sign) }
            }
            TransactionType.EXPENSE -> {
                transaction.fromWalletId?.let { addToBalance(it, transaction.amount.negate() * sign) }
            }
            TransactionType.TRANSFER -> {
                transaction.fromWalletId?.let { addToBalance(it, transaction.amount.negate() * sign) }
                // Credit exactly what was credited originally so cross-currency
                // transfers reverse cleanly. Legacy rows without it fall back to amount.
                val credited = transaction.destinationAmount ?: transaction.amount
                transaction.toWalletId?.let { addToBalance(it, credited * sign) }
            }
        }
    }

    private suspend fun addToBalance(walletId: String, delta: BigDecimal) {
        val wallet = walletRepository.getWalletById(walletId) ?: return
        val balance = wallet.balance + delta
        // One that is too large already is from before there was a limit, and has to be able to get smaller
        if (wallet.balance.isStorable()) balance.requireStorable()
        walletRepository.updateWallet(wallet.copy(balance = balance, updatedAt = System.currentTimeMillis()))
    }
}
