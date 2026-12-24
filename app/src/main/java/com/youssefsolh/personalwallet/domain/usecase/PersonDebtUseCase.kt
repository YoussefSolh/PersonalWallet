package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/**
 * Lending to and borrowing from people.
 *
 * Money that goes through a wallet is recorded there as a transaction, so the balance is
 * right. It is not income or spending: reports and budgets leave it out. The debt and its
 * transactions always change together, which is why those transactions can only be deleted
 * from here.
 */
class PersonDebtUseCase @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    /** Records a new debt. With a [walletId] the money leaves or enters that wallet. */
    suspend fun add(debt: PersonDebt, walletId: String?): Result<Unit> = resultOf {
        require(debt.amount.signum() > 0) { "A debt needs an amount" }
        transactionRunner.runInTransaction {
            val lent = debt.direction == DebtDirection.LENT
            val transactionId = walletId?.let {
                book(
                    debt = debt,
                    walletId = it,
                    amount = debt.amount,
                    date = debt.date,
                    comesIn = !lent,
                    category = if (lent) SystemCategories.DEBT_LENT else SystemCategories.DEBT_BORROWED
                )
            }
            debtRepository.insertDebt(debt.copy(transactionId = transactionId))
        }
    }

    /** Records that a part, or all, of the debt was paid back. */
    suspend fun addPayment(debtId: String, amount: BigDecimal, date: Long, walletId: String?): Result<Unit> = resultOf {
        require(amount.signum() > 0) { "A payment needs an amount" }
        transactionRunner.runInTransaction {
            val current = find(debtId)
            if (amount > current.remaining) {
                throw DomainException(DomainError.PAYMENT_TOO_LARGE, "More than what is left of the debt")
            }
            val lent = current.debt.direction == DebtDirection.LENT
            val transactionId = walletId?.let {
                book(
                    debt = current.debt,
                    walletId = it,
                    amount = amount,
                    date = date,
                    comesIn = lent,
                    category = if (lent) SystemCategories.DEBT_REPAID_TO_ME else SystemCategories.DEBT_REPAID_BY_ME
                )
            }
            debtRepository.insertPayment(
                DebtPayment(
                    id = UUID.randomUUID().toString(),
                    debtId = debtId,
                    amount = amount,
                    date = date,
                    transactionId = transactionId
                )
            )
        }
    }

    /** Changes what the debt is called and when it is due. Its transactions take over the new name. */
    suspend fun edit(debtId: String, person: String, description: String, dueDate: Long?): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val current = find(debtId)
            val changed = current.debt.copy(
                person = person,
                description = description,
                dueDate = dueDate,
                updatedAt = System.currentTimeMillis()
            )
            debtRepository.updateDebt(changed)
            current.transactionIds().forEach { id ->
                transactionRepository.getTransactionById(id)?.let {
                    transactionRepository.updateTransaction(it.copy(description = label(changed), updatedAt = changed.updatedAt))
                }
            }
        }
    }

    /** Takes a payment back, also from the wallet it went through. */
    suspend fun deletePayment(debtId: String, paymentId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val payment = find(debtId).payments.firstOrNull { it.id == paymentId } ?: return@runInTransaction
            payment.transactionId?.let { unbook(it) }
            debtRepository.deletePayment(paymentId)
        }
    }

    /** Deletes the debt with its payments, as if it had never been there: the wallets go back too. */
    suspend fun delete(debtId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            find(debtId).transactionIds().forEach { unbook(it) }
            debtRepository.deleteDebt(debtId)
        }
    }

    private suspend fun find(debtId: String): PersonDebtWithPayments = debtRepository.getById(debtId)
        ?: throw DomainException(DomainError.DEBT_NOT_FOUND, "This debt no longer exists")

    private fun PersonDebtWithPayments.transactionIds() =
        (payments.map { it.transactionId } + debt.transactionId).filterNotNull()

    private fun label(debt: PersonDebt): String =
        (if (debt.description.isBlank()) debt.person else "${debt.person}: ${debt.description}")
            .cutTo(Limits.DESCRIPTION_LENGTH)

    /** Records money moving through a wallet and returns the transaction's id. */
    private suspend fun book(
        debt: PersonDebt,
        walletId: String,
        amount: BigDecimal,
        date: Long,
        comesIn: Boolean,
        category: String
    ): String {
        val wallet = walletRepository.getWalletById(walletId)
            ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")
        if (wallet.currency != debt.currency) {
            throw DomainException(DomainError.WALLET_CURRENCY_DIFFERS, "The debt is in ${debt.currency}")
        }
        val transaction = Transaction(
            id = UUID.randomUUID().toString(),
            amount = amount,
            type = if (comesIn) TransactionType.INCOME else TransactionType.EXPENSE,
            description = label(debt),
            categoryId = category,
            fromWalletId = if (comesIn) null else walletId,
            toWalletId = if (comesIn) walletId else null,
            timestamp = date
        )
        addTransactionUseCase(transaction).getOrThrow()
        return transaction.id
    }

    private suspend fun unbook(transactionId: String) {
        // Gone when its wallet was deleted; then there is no balance to correct either
        val transaction = transactionRepository.getTransactionById(transactionId) ?: return
        deleteTransactionUseCase(transaction, fromDebt = true).getOrThrow()
    }
}
