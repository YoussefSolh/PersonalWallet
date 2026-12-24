package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.isGoal
import java.math.BigDecimal
import java.math.RoundingMode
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
     * converting between the two wallets' currencies at the current rates.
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
        val converted = if (
            fromCurrency != null && toCurrency != null &&
            fromCurrency.exchangeRateToDefault.signum() > 0 && toCurrency.exchangeRateToDefault.signum() > 0
        ) {
            toCurrency.fromDefault(fromCurrency.toDefault(transaction.amount))
                .setScale(2, RoundingMode.HALF_UP)
        } else {
            transaction.amount
        }
        return transaction.copy(destinationAmount = converted)
    }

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
        val wallet = walletId?.let { walletRepository.getWalletById(it) } ?: return transaction
        val defaultCurrency = currencyRepository.getDefaultCurrencySync()
        val walletCurrency = currencyRepository.getCurrencyByCode(wallet.currency)
        if (defaultCurrency == null || walletCurrency == null) {
            return transaction.copy(
                originalCurrency = wallet.currency,
                defaultCurrency = defaultCurrency?.code ?: wallet.currency,
                exchangeRate = BigDecimal.ONE,
                amountInDefaultCurrency = transaction.amount
            )
        }
        return transaction.copy(
            originalCurrency = wallet.currency,
            defaultCurrency = defaultCurrency.code,
            exchangeRate = walletCurrency.exchangeRateToDefault,
            amountInDefaultCurrency = walletCurrency.toDefault(transaction.amount).setScale(2, RoundingMode.HALF_UP)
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
                balance = wallet.balance + delta,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
