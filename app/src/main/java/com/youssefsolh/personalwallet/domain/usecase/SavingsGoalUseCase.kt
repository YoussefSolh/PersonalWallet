package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.isFinishedGoal
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** What the form of a savings goal holds. */
data class GoalDetails(
    val label: GoalLabel,
    val currency: String,
    val target: BigDecimal,
    /** The last moment of the day it should be reached by, or null. */
    val date: Long? = null,
    /** Money for the goal that is in none of the app's wallets. Null leaves it as it is when editing. */
    val alreadySaved: BigDecimal? = null
)

/**
 * Savings goals: setting them up, moving money in and out, and closing them.
 *
 * A goal is a wallet of its own kind that money reaches and leaves only by transfers. So it is
 * part of the total, of the history and of every backup, and what is saved never counts as spent.
 */
class SavingsGoalUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val deleteWalletUseCase: DeleteWalletUseCase,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    /** Returns the id of the new goal. */
    suspend fun create(details: GoalDetails): Result<String> = resultOf {
        require(details.target.signum() > 0) { "A goal needs an amount" }
        val start = details.alreadySaved ?: BigDecimal.ZERO
        val now = System.currentTimeMillis()
        val goal = Wallet(
            id = UUID.randomUUID().toString(),
            name = details.label.text,
            balance = start,
            openingBalance = start,
            currency = details.currency,
            createdAt = now,
            updatedAt = now,
            kind = WalletKind.SAVINGS,
            goalAmount = details.target,
            goalDate = details.date
        )
        walletRepository.insertWallet(goal)
        goal.id
    }

    suspend fun edit(goalId: String, details: GoalDetails): Result<Unit> = resultOf {
        require(details.target.signum() > 0) { "A goal needs an amount" }
        transactionRunner.runInTransaction {
            val stored = goOn(findOpen(goalId))
            if (stored.currency != details.currency && transactionRepository.hasTransactions(goalId)) {
                throw DomainException(DomainError.WALLET_CURRENCY_LOCKED, "This goal already has transfers")
            }
            if (stored.currency != details.currency) transactionRepository.partDeletedFrom(goalId)
            val now = System.currentTimeMillis()
            // Another amount or another day is a new plan, which starts today with what is there
            val isSamePlan = stored.goalAmount?.compareTo(details.target) == 0 && stored.goalDate == details.date
            val start = details.alreadySaved ?: stored.openingBalance
            val balance = stored.balance + start - stored.openingBalance
            if (balance.signum() < 0 && balance < stored.balance) {
                throw DomainException(DomainError.MORE_THAN_IN_GOAL, "More was taken out already")
            }
            walletRepository.updateWallet(
                stored.copy(
                    name = details.label.text,
                    currency = details.currency,
                    goalAmount = details.target,
                    goalDate = details.date,
                    // Corrected on both sides, so that the balance still follows from the history
                    openingBalance = start,
                    balance = balance,
                    createdAt = if (isSamePlan) stored.createdAt else now,
                    updatedAt = now
                )
            )
        }
    }

    /**
     * Moves [amount] from an everyday wallet into the goal, and returns the transfer. [received] is
     * what arrives when the two have different currencies; null takes the saved rate.
     */
    suspend fun putAside(goalId: String, walletId: String, amount: BigDecimal, received: BigDecimal? = null): Result<Transaction> =
        resultOf {
            transactionRunner.runInTransaction {
                transfer(from = findWallet(walletId), to = findOpen(goalId), amount = amount, received = received)
            }
        }

    /** The other way round. There can't be more taken out than there is. */
    suspend fun takeOut(goalId: String, walletId: String, amount: BigDecimal, received: BigDecimal? = null): Result<Transaction> =
        resultOf {
            transactionRunner.runInTransaction {
                val goal = findOpen(goalId)
                if (amount > goal.balance) throw DomainException(DomainError.MORE_THAN_IN_GOAL, "Not that much in the goal")
                // Only then does it make a difference. Otherwise there is nothing more to take back than the transfer
                val from = if (amount.compareTo(goal.balance) == 0) goOn(goal) else goal
                transfer(from = from, to = findWallet(walletId), amount = amount, received = received)
            }
        }

    /** Moves what is there into the wallet and closes the goal, which stays with its history. */
    suspend fun finish(goalId: String, walletId: String?, received: BigDecimal? = null): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            moveEverything(findOpen(goalId), walletId, received)
            pauseRegularTransfers(goalId)
            walletRepository.updateWallet(
                find(goalId).copy(kind = WalletKind.FINISHED_GOAL, updatedAt = System.currentTimeMillis())
            )
        }
    }

    /** Opens a finished goal again. It is empty: the money is where it was moved to. */
    suspend fun reopen(goalId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            walletRepository.updateWallet(
                find(goalId).copy(kind = WalletKind.SAVINGS, updatedAt = System.currentTimeMillis())
            )
        }
    }

    /**
     * Moves what is there into the wallet and removes the goal. Its transfers stay in the history
     * of the wallets they went to and came from.
     */
    suspend fun delete(goalId: String, walletId: String?, received: BigDecimal? = null): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            moveEverything(find(goalId), walletId, received)
            pauseRegularTransfers(goalId)
            deleteWalletUseCase(goalId).getOrThrow()
        }
    }

    private suspend fun find(goalId: String): Wallet = walletRepository.getWalletById(goalId)?.takeIf { it.isGoal }
        ?: throw DomainException(DomainError.GOAL_NOT_FOUND, "This goal no longer exists")

    private suspend fun findOpen(goalId: String): Wallet {
        val goal = find(goalId)
        if (goal.isFinishedGoal) throw DomainException(DomainError.GOAL_NOT_FOUND, "This goal is finished")
        return goal
    }

    /** One that got its money back after it was finished goes on as if it had not been, also when it is empty again. */
    private suspend fun goOn(goal: Wallet): Wallet =
        goal.copy(kind = WalletKind.SAVINGS).also { if (it != goal) walletRepository.updateWallet(it) }

    private suspend fun findWallet(walletId: String): Wallet = walletRepository.getWalletById(walletId)
        ?.takeUnless { it.isFinishedGoal }
        ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")

    private suspend fun moveEverything(goal: Wallet, walletId: String?, received: BigDecimal?) {
        if (goal.balance.signum() == 0) return
        val wallet = findWallet(
            walletId ?: throw DomainException(DomainError.GOAL_HOLDS_MONEY, "Nobody said where the money goes")
        )
        if (goal.balance.signum() > 0) {
            transfer(from = goal, to = wallet, amount = goal.balance, received = received)
        } else {
            // More was taken out than put in, because an earlier transfer was deleted: the wallet makes up for it
            val lacking = goal.balance.negate()
            val inWallet = balanceUpdater.withDestinationAmount(transaction(goal, wallet, lacking)).destinationAmount ?: lacking
            transfer(from = wallet, to = goal, amount = inWallet, received = lacking)
        }
    }

    private suspend fun transfer(from: Wallet, to: Wallet, amount: BigDecimal, received: BigDecimal?): Transaction {
        // What a goal lacks may be too little to be anything in the wallet's currency
        require(amount.signum() > 0 || received != null && received.signum() > 0) { "A transfer needs an amount" }
        val transaction = transaction(from, to, amount).copy(destinationAmount = received.takeIf { from.currency != to.currency })
        addTransactionUseCase(transaction).getOrThrow()
        return transaction
    }

    private fun transaction(from: Wallet, to: Wallet, amount: BigDecimal) = Transaction(
        id = UUID.randomUUID().toString(),
        amount = amount,
        type = TransactionType.TRANSFER,
        // The names of the wallets say what it was
        description = "",
        categoryId = SystemCategories.TRANSFER,
        fromWalletId = from.id,
        toWalletId = to.id
    )

    /** They would have nowhere to go. They stay, paused, because the next goal may need them. */
    private suspend fun pauseRegularTransfers(goalId: String) {
        recurringRepository.getAll().first()
            .filter { !it.isPaused && (it.toWalletId == goalId || it.fromWalletId == goalId) }
            .forEach { recurringRepository.update(it.copy(isPaused = true, updatedAt = System.currentTimeMillis())) }
    }
}
