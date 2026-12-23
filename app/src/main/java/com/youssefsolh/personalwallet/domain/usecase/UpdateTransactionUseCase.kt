package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject

class UpdateTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(oldTransaction: Transaction, newTransaction: Transaction): Result<Unit> {
        return try {
            transactionRunner.runInTransaction {
                // Reverse what is actually stored, not what the UI last saw
                val stored = transactionRepository.getTransactionById(oldTransaction.id)
                    ?: throw DomainException(
                        DomainError.TRANSACTION_NOT_FOUND,
                        "Transaction ${oldTransaction.id} not found"
                    )

                val legsUnchanged = stored.type == newTransaction.type &&
                    stored.amount.compareTo(newTransaction.amount) == 0 &&
                    stored.fromWalletId == newTransaction.fromWalletId &&
                    stored.toWalletId == newTransaction.toWalletId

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

                val prepared = if (legsUnchanged) {
                    // Keep the conversion and currency data recorded when the row was written
                    newTransaction.copy(
                        destinationAmount = stored.destinationAmount,
                        originalCurrency = stored.originalCurrency,
                        defaultCurrency = stored.defaultCurrency,
                        exchangeRate = stored.exchangeRate,
                        amountInDefaultCurrency = stored.amountInDefaultCurrency
                    ).let {
                        // Rows written before destinationAmount existed still need one
                        if (it.type == TransactionType.TRANSFER && it.destinationAmount == null) {
                            balanceUpdater.withDestinationAmount(it)
                        } else {
                            it
                        }
                    }
                } else {
                    // Amount or wallets changed: convert again at current rates
                    balanceUpdater.prepare(newTransaction.copy(destinationAmount = null))
                }

                val updated = prepared.copy(updatedAt = System.currentTimeMillis())
                transactionRepository.updateTransaction(updated)
                balanceUpdater.apply(updated)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
