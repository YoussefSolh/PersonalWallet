package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.inProportion
import com.youssefsolh.personalwallet.domain.util.isGoal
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
     * converted amounts of [stored] in proportion to its new amount, see [inProportion].
     */
    suspend fun withRecordedRate(transaction: Transaction, stored: Transaction): Transaction {
        fun rescale(recorded: BigDecimal, decimals: Int): BigDecimal = stored.inProportion(recorded, transaction.amount, decimals)
        val creditedIn = stored.toWalletId?.let { walletRepository.getWalletById(it) }?.currency
        return transaction.copy(
            destinationAmount = stored.destinationAmount?.let { credited ->
                // The wallet it went to may have been deleted since
                rescale(credited, creditedIn?.let { decimalsOf(it) } ?: credited.scale())
            },
            originalCurrency = stored.originalCurrency,
            defaultCurrency = stored.defaultCurrency,
            exchangeRate = stored.exchangeRate,
            amountInDefaultCurrency = rescale(stored.amountInDefaultCurrency, decimalsOf(stored.defaultCurrency))
        )
    }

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
     * what is saved would count as earned or spent.
     */
    suspend fun prepare(transaction: Transaction): Transaction {
        val isTransfer = transaction.type == TransactionType.TRANSFER
        if (!isTransfer && listOfNotNull(transaction.fromWalletId, transaction.toWalletId).any { isSavingsGoal(it) }) {
            throw DomainException(DomainError.GOAL_TAKES_ONLY_TRANSFERS, "Not a transfer")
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
            exchangeRate = if (inDefault == null || walletCurrency == null) BigDecimal.ZERO else walletCurrency.exchangeRateToDefault,
            amountInDefaultCurrency = inDefault ?: BigDecimal.ZERO
        )
    }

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
        walletRepository.updateWallet(
            wallet.copy(
                balance = (wallet.balance + delta).requireStorable(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
