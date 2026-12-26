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
import com.youssefsolh.personalwallet.domain.util.PaymentPart
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.inPairs
import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.tidyName
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** A payment as it was before it was deleted, so that this can be undone. */
data class DeletedPayment(
    val payment: DebtPayment,
    /** What was taken out of a wallet with it. Null when the payment did not go through one. */
    val transaction: DeletedTransaction? = null,
    /** The payment of another debt that it was set off with. One is worth nothing without the other. */
    val otherHalf: DebtPayment? = null
)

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
    private val undoDeleteTransactionUseCase: UndoDeleteTransactionUseCase,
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

    /** Records that a part, or all, of the debt was paid back. [undoPayments] takes what it returns. */
    suspend fun addPayment(debtId: String, amount: BigDecimal, date: Long, walletId: String?): Result<DebtPayment> =
        resultOf { transactionRunner.runInTransaction { pay(debtId, amount, date, walletId) } }

    /**
     * Records one payment for several debts, all of it or nothing. The [parts] are those the user has
     * seen, see [com.youssefsolh.personalwallet.domain.util.PaymentPlanner]. Money goes through the
     * wallet, but not what is only set off, which is recorded in pairs, one half on each side. Returns what was
     * recorded, for [undoPayments].
     */
    suspend fun addPayments(parts: List<PaymentPart>, date: Long, walletId: String?): Result<List<DebtPayment>> = resultOf {
        transactionRunner.runInTransaction {
            val (setOff, paid) = parts.partition { it.isSetOff }
            // Both halves one after the other: before the second is there, the first does not count
            setOff.inPairs { find(it).debt.direction == DebtDirection.LENT }.flatMap { pair ->
                val setOffId = UUID.randomUUID().toString()
                listOf(pair.lentId, pair.borrowedId).map { pay(it, pair.amount, date, walletId = null, setOffId) }
            } + paid.map { pay(it.debtId, it.amount, date, walletId) }
        }
    }

    /** Takes back what [addPayment] or [addPayments] has recorded. What is gone already is no obstacle. */
    suspend fun undoPayments(payments: List<DebtPayment>): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            payments.forEach { payment -> debtRepository.getById(payment.debtId)?.takeBack(payment.id) }
        }
    }

    private suspend fun pay(debtId: String, amount: BigDecimal, date: Long, walletId: String?, setOffId: String? = null): DebtPayment {
        require(amount.signum() > 0) { "A payment needs an amount" }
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
        val payment = DebtPayment(
            id = UUID.randomUUID().toString(),
            debtId = debtId,
            amount = amount,
            date = date,
            transactionId = transactionId,
            setOffId = setOffId
        )
        debtRepository.insertPayment(payment)
        return payment
    }

    /** Changes what the debt is called and when it is due. Its transactions take over the new name. */
    suspend fun edit(debtId: String, person: String, description: String, dueDate: Long?): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val current = find(debtId)
            current.changeTo(current.debt.copy(person = person, description = description, dueDate = dueDate))
        }
    }

    /**
     * Corrects the name of a person in all debts at once, whatever way it was typed in each of them.
     * When there are debts with somebody called [newName] already, the two are one person from then on.
     */
    suspend fun rename(person: String, newName: String): Result<Unit> = resultOf {
        val name = tidyName(newName).cutTo(Limits.NAME_LENGTH)
        require(personKey(name).isNotEmpty()) { "A person needs a name" }
        val keys = setOf(personKey(person), personKey(name))
        transactionRunner.runInTransaction {
            debtRepository.getAll().first()
                .filter { personKey(it.debt.person) in keys && it.debt.person != name }
                .forEach { it.changeTo(it.debt.copy(person = name)) }
        }
    }

    private suspend fun PersonDebtWithPayments.changeTo(debt: PersonDebt) {
        val changed = debt.copy(updatedAt = System.currentTimeMillis())
        debtRepository.updateDebt(changed)
        transactionIds().forEach { id ->
            transactionRepository.getTransactionById(id)?.let {
                transactionRepository.updateTransaction(it.copy(description = changed.label, updatedAt = changed.updatedAt))
            }
        }
    }

    /**
     * Takes a payment back, also from the wallet it went through, and from the debt it was set off against. Returns what [restorePayment] needs
     * to undo that, or null when the payment was gone already.
     */
    suspend fun deletePayment(debtId: String, paymentId: String): Result<DeletedPayment?> = resultOf {
        transactionRunner.runInTransaction { find(debtId).takeBack(paymentId) }
    }

    private suspend fun PersonDebtWithPayments.takeBack(paymentId: String): DeletedPayment? {
        val payment = payments.firstOrNull { it.id == paymentId } ?: return null
        val transaction = payment.transactionId?.let { unbook(it) }
        val otherHalf = debtRepository.getOtherHalf(payment)
        listOfNotNull(payment, otherHalf).forEach { debtRepository.deletePayment(it.id) }
        return DeletedPayment(payment, transaction, otherHalf)
    }

    /** Puts a deleted payment back the way it was, with its transaction. */
    suspend fun restorePayment(deleted: DeletedPayment): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val payment = deleted.payment
            // Already back: undoing twice must not count it twice
            if (find(payment.debtId).payments.any { it.id == payment.id }) return@runInTransaction
            val halves = listOfNotNull(payment, deleted.otherHalf)
            if (halves.any { it.amount > find(it.debtId).remaining }) {
                throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "Something else was paid in the meantime")
            }
            deleted.transaction?.let { undoDeleteTransactionUseCase(it).getOrThrow() }
            halves.forEach { debtRepository.insertPayment(it) }
        }
    }

    /** Deletes the debt with its payments, as if it had never been there: the wallets go back too, and what was set off is open again. */
    suspend fun delete(debtId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val current = find(debtId)
            // The money for a bill was spent all the same: see SharedExpenseUseCase.giveUp
            if (current.debt.expenseId != null) throw DomainException(DomainError.EXPENSE_IS_SHARED, "Its expense has to change with it")
            current.transactionIds().forEach { unbook(it) }
            debtRepository.deleteDebt(debtId)
        }
    }

    private suspend fun find(debtId: String): PersonDebtWithPayments = debtRepository.getById(debtId)
        ?: throw DomainException(DomainError.DEBT_NOT_FOUND, "This debt no longer exists")

    private fun PersonDebtWithPayments.transactionIds() =
        (payments.map { it.transactionId } + debt.transactionId).filterNotNull()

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
            description = debt.label,
            categoryId = category,
            fromWalletId = if (comesIn) null else walletId,
            toWalletId = if (comesIn) walletId else null,
            timestamp = date
        )
        addTransactionUseCase(transaction).getOrThrow()
        return transaction.id
    }

    private suspend fun unbook(transactionId: String): DeletedTransaction? {
        // Gone when its wallet was deleted; then there is no balance to correct either
        val transaction = transactionRepository.getTransactionById(transactionId) ?: return null
        return deleteTransactionUseCase(transaction, fromDebt = true).getOrThrow()
    }
}

/** What the transactions of a debt are called. */
internal val PersonDebt.label: String
    get() = (if (description.isBlank()) person else "$person: $description").cutTo(Limits.DESCRIPTION_LENGTH)
