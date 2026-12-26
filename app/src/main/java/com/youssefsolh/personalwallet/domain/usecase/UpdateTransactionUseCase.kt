package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.debitCardWalletId
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

class UpdateTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    /**
     * [fee] is what a transfer cost, in the currency of the wallet it leaves: zero takes a fee away,
     * null leaves it as it is. Either way it goes along to another wallet and another day.
     *
     * [received] is what has arrived in a wallet with another currency. When it is null nobody has
     * said that, and it is worked out: at the rate the transfer was recorded at while its wallets
     * stay the same, otherwise at the current one.
     *
     * [isShared] is for [SharedExpenseUseCase], which changes the debts of a shared expense with it.
     */
    suspend operator fun invoke(
        oldTransaction: Transaction,
        newTransaction: Transaction,
        fee: BigDecimal? = null,
        received: BigDecimal? = null,
        isShared: Boolean = false
    ): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            // Reverse what is actually stored, not what the UI last saw
            val stored = transactionRepository.getTransactionById(oldTransaction.id)
                ?: throw DomainException(
                    DomainError.TRANSACTION_NOT_FOUND,
                    "Transaction ${oldTransaction.id} not found"
                )

            stored.requireNotElsewhere(transactionRepository)
            if (!isShared) listOf(stored, newTransaction).forEach { it.requireNotShared() }
            val storedFee = fees.of(stored)
            balanceUpdater.withoutOverdrawingGoals(stored, newTransaction) {
                changeFee(storedFee, change(stored, newTransaction, received), fee ?: storedFee?.amount ?: BigDecimal.ZERO)
            }
        }
    }

    private suspend fun changeFee(stored: Transaction?, transfer: Transaction, amount: BigDecimal) {
        when {
            // Only a transfer has one
            amount.signum() <= 0 || transfer.type != TransactionType.TRANSFER -> stored?.let { fees.delete(it) }
            stored == null -> fees.add(transfer, amount)
            else -> {
                val changed = stored.copy(
                    amount = amount, fromWalletId = transfer.fromWalletId, timestamp = transfer.timestamp, parts = emptyList(),
                    debitCardId = transfer.debitCardId
                )
                if (changed != stored) change(stored, changed)
            }
        }
    }

    /** Returns what is stored now. */
    private suspend fun change(stored: Transaction, newTransaction: Transaction, received: BigDecimal? = null): Transaction {
        // Without a wallet only the user knows the currency
        val currency = if (newTransaction.isPaidByOthers) newTransaction.originalCurrency else stored.originalCurrency
        val walletsUnchanged = stored.type == newTransaction.type && currency == stored.originalCurrency &&
            stored.fromWalletId == newTransaction.fromWalletId &&
            stored.toWalletId == newTransaction.toWalletId
        // Within one currency nothing else can arrive than what has left
        val arrived = received?.takeIf {
            balanceUpdater.isBetweenCurrencies(newTransaction.copy(originalCurrency = stored.originalCurrency))
        }
        val legsUnchanged = walletsUnchanged && stored.amount.compareTo(newTransaction.amount) == 0 &&
            (arrived == null || stored.destinationAmount?.compareTo(arrived) == 0)

        if (stored.isDebt && stored.debtSettled && !(legsUnchanged && newTransaction.isDebt)) {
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

        val prepared = if (legsUnchanged || walletsUnchanged && stored.amount.signum() > 0) {
            val recorded = balanceUpdater.withRecordedRate(newTransaction, stored)
            // Rows written before the credited amount was stored still need one
            balanceUpdater.withDestinationAmount(if (arrived == null) recorded else recorded.copy(destinationAmount = arrived))
        } else {
            // Other wallets, other currencies: convert again at current rates, unless the user knows what arrived
            balanceUpdater.prepare(
                newTransaction.copy(destinationAmount = arrived, originalCurrency = currency)
            )
        }

        // What was found at the bank was this amount, in this wallet and on this day
        val isStillFound = legsUnchanged && LocalDays.number(stored.timestamp) == LocalDays.number(newTransaction.timestamp)
        val updated = prepared.copy(
            updatedAt = System.currentTimeMillis(),
            isChecked = stored.isChecked && isStillFound,
            // Of another type it would mean something else: a settlement that became an expense is nobody's fee
            relatedTransactionId = newTransaction.relatedTransactionId.takeIf { stored.type == newTransaction.type },
            // A card pays from one account only
            debitCardId = newTransaction.debitCardId.takeIf {
                it != stored.debitCardId || newTransaction.debitCardWalletId == stored.debitCardWalletId
            }
        ).requireStorable()
        transactionRepository.updateTransaction(updated)
        balanceUpdater.apply(updated)
        return updated
    }
}
