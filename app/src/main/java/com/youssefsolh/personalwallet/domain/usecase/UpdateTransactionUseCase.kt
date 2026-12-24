package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

class UpdateTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(oldTransaction: Transaction, newTransaction: Transaction): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            // Reverse what is actually stored, not what the UI last saw
            val stored = transactionRepository.getTransactionById(oldTransaction.id)
                ?: throw DomainException(
                    DomainError.TRANSACTION_NOT_FOUND,
                    "Transaction ${oldTransaction.id} not found"
                )

            if (stored.categoryId in SystemCategories.personDebtIds) {
                throw DomainException(DomainError.TRANSACTION_BELONGS_TO_DEBT, "Change it from the debt")
            }
            val walletsUnchanged = stored.type == newTransaction.type &&
                stored.fromWalletId == newTransaction.fromWalletId &&
                stored.toWalletId == newTransaction.toWalletId
            val legsUnchanged = walletsUnchanged && stored.amount.compareTo(newTransaction.amount) == 0

            if (!legsUnchanged && stored.isDebt && stored.debtSettled) {
                throw DomainException(
                    DomainError.DEBT_SETTLED_CANNOT_EDIT,
                    "This debt has been settled. Delete its settlement before changing the amount, type or wallets."
                )
            }
            if (!legsUnchanged && transactionRepository.findDebtSettledBy(stored.id) != null) {
                throw DomainException(
                    DomainError.SETTLEMENT_CANNOT_EDIT,
                    "This transfer settles a debt. Delete it and settle the debt again instead of changing the amount, type or wallets."
                )
            }

            balanceUpdater.reverse(stored)

            val prepared = if (walletsUnchanged && stored.amount.signum() > 0) {
                // Keep the rate the row was recorded at, which may be the bank's rather
                // than ours, and scale the converted amounts with the new amount
                fun rescale(recorded: BigDecimal): BigDecimal = if (legsUnchanged) {
                    recorded
                } else {
                    recorded.multiply(newTransaction.amount).divide(stored.amount, 2, RoundingMode.HALF_UP)
                }
                balanceUpdater.withDestinationAmount(
                    newTransaction.copy(
                        // Null on rows written before it existed, which still need one
                        destinationAmount = stored.destinationAmount?.let(::rescale),
                        originalCurrency = stored.originalCurrency,
                        defaultCurrency = stored.defaultCurrency,
                        exchangeRate = stored.exchangeRate,
                        amountInDefaultCurrency = rescale(stored.amountInDefaultCurrency)
                    )
                )
            } else {
                // Other wallets, other currencies: convert again at current rates
                balanceUpdater.prepare(
                    newTransaction.copy(destinationAmount = null, originalCurrency = stored.originalCurrency)
                )
            }

            val updated = prepared.copy(updatedAt = System.currentTimeMillis()).requireStorable()
            transactionRepository.updateTransaction(updated)
            balanceUpdater.apply(updated)
        }
    }
}
