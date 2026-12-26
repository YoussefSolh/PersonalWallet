package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Deletes a wallet (soft delete) together with its own income and expense rows and its debit cards.
 *
 * Transfers to and from other wallets are kept: they moved real money in or out of
 * wallets that still exist, so removing them would change those balances. They show
 * the deleted wallet as "Deleted wallet".
 *
 * A savings goal has to be empty: see [SavingsGoalUseCase.delete].
 */
class DeleteWalletUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val debitCardRepository: DebitCardRepository,
    private val transactionRunner: TransactionRunner,
    private val debtRepository: PersonDebtRepository
) {
    /** Whether friends still owe something of a bill that was paid from this wallet. */
    suspend fun leavesDebts(walletId: String): Boolean = debtsOfBills(walletId).any { !it.isSettled }

    private suspend fun debtsOfBills(walletId: String): List<PersonDebtWithPayments> = debtRepository.getAll().first().filter { item ->
        item.debt.expenseId?.let { transactionRepository.getTransactionById(it) }?.fromWalletId == walletId
    }

    suspend operator fun invoke(walletId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val wallet = walletRepository.getWalletById(walletId)
                ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")
            if (wallet.isGoal && wallet.balance.signum() != 0) {
                throw DomainException(DomainError.GOAL_HOLDS_MONEY, "The money has to be moved first")
            }
            // The bill goes with the wallet, but the friends still owe their parts: from now on these are debts like any other
            debtsOfBills(walletId).forEach { debtRepository.updateDebt(it.debt.copy(expenseId = null, updatedAt = System.currentTimeMillis())) }
            transactionRepository.deleteIncomeAndExpensesForWallet(walletId)
            debitCardRepository.deleteOf(walletId)
            walletRepository.deleteWallet(walletId)
        }
    }
}
