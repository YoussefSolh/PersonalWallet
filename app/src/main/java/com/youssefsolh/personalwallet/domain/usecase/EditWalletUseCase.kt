package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.balanceAdjustment
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Edits a wallet's name, currency and balance.
 *
 * - `createdAt` and everything else not on the form is kept.
 * - The currency can only change while the wallet has no transactions, because
 *   existing amounts would otherwise be read in the wrong currency.
 * - In a wallet without transactions a new balance is what the wallet starts with.
 * - Otherwise it is never written directly. The difference is recorded as a balance
 *   adjustment income or expense, so the history still adds up.
 * - Null leaves the balance alone.
 */
class EditWalletUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(
        walletId: String,
        name: String,
        balance: BigDecimal?,
        currency: String,
        /** Whether the wallet counts in the total. Null leaves it as it is. */
        isInTotal: Boolean? = null
    ): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val stored = walletRepository.getWalletById(walletId)
                ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")

            val isUnused = !hasTransactions(walletId)
            if (stored.currency != currency && !isUnused) {
                throw DomainException(
                    DomainError.WALLET_CURRENCY_LOCKED,
                    "The currency can't be changed because this wallet already has transactions."
                )
            }

            if (stored.currency != currency) transactionRepository.partDeletedFrom(walletId)

            val start = balance?.takeIf { isUnused }
            walletRepository.updateWallet(
                stored.copy(
                    name = name,
                    currency = currency,
                    balance = start ?: stored.balance,
                    openingBalance = start ?: stored.openingBalance,
                    isInTotal = isInTotal ?: stored.isInTotal,
                    updatedAt = System.currentTimeMillis()
                )
            )

            val difference = if (balance != null && !isUnused) balance - stored.balance else BigDecimal.ZERO
            if (difference.signum() != 0) addTransactionUseCase(balanceAdjustment(walletId, difference)).getOrThrow()
        }
    }

    suspend fun hasTransactions(walletId: String): Boolean =
        transactionRepository.hasTransactions(walletId)
}
