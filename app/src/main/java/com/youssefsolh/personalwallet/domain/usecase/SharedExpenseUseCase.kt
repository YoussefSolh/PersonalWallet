package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.byPerson
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.sharing.debtChanges
import com.youssefsolh.personalwallet.domain.sharing.inProportionTo
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Who has a part of an expense besides the user. */
sealed interface Sharing {
    /** The user has paid, and the friends owe their parts. */
    data class PaidByMe(val friends: List<FriendPart>) : Sharing

    /** Somebody else has paid, and the user owes them the whole expense, which is the user's part. */
    data class PaidBy(val person: String) : Sharing
}

data class ExpenseName(
    /** What the user has written. Null when that is nothing. */
    val description: String?,
    val categoryId: String,
    /** As it is stored, for a category that the user has made. */
    val categoryName: String?
)

/** A shared expense that has just been saved, with what it takes to undo that. */
data class SavedSharing(
    /** As they are stored now. */
    val expense: Transaction,
    val debts: List<PersonDebtWithPayments>,
    /** As they were stored before. Null and empty for a new one. */
    val previous: Transaction? = null,
    val previousDebts: List<PersonDebtWithPayments> = emptyList(),
    val previousLent: List<Transaction> = emptyList(),
    /** What it had cost, when it was a transfer. */
    val previousFee: Transaction? = null
)

/**
 * Expenses that are shared with friends. The expense is only the user's own part. What the user has paid for the others is lent:
 * a transaction of its own in the same wallet for each of them, with the debt it belongs to. So every sum of the
 * app is right without knowing about bills. The expense, the debts and what was lent only ever change together, which is
 * why such an expense can only be saved and deleted from here. Everything else is passed on.
 */
class SharedExpenseUseCase @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val transactionRepository: TransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val categoryRepository: CategoryRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val addTransaction: AddTransactionUseCase,
    private val updateTransaction: UpdateTransactionUseCase,
    private val deleteTransaction: DeleteTransactionUseCase,
    private val undoDeleteTransaction: UndoDeleteTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    /** The debts that came from an expense. */
    suspend fun debtsOf(expenseId: String): List<PersonDebtWithPayments> = debtRepository.getOfExpense(expenseId)

    /** The names of everybody the user has or had debts with, the latest first. */
    suspend fun people(): List<String> = debtRepository.getAll().first().byPerson().map { it.name }

    /** What the expense is called that this debt came from. Null for any other debt. */
    suspend fun nameOfExpense(debtId: String): ExpenseName? {
        val expense = debtRepository.getById(debtId)?.debt?.expenseId?.let { transactionRepository.getTransactionById(it) } ?: return null
        val category = categoryRepository.getCategoryById(expense.categoryId)
        return ExpenseName(expense.description.trim().ifEmpty { null }, expense.categoryId, category?.name)
    }

    /**
     * Saves [expense], whose amount is the user's part, in place of [existing] or as a new one. Without a [sharing] it is an
     * expense like any other from now on, or a transfer, which can have a [fee] and an amount that was [received]. Fails when somebody has paid back more than their new part.
     */
    suspend fun save(
        existing: Transaction?,
        expense: Transaction,
        sharing: Sharing?,
        fee: BigDecimal? = null,
        received: BigDecimal? = null
    ): Result<SavedSharing> = resultOf {
        transactionRunner.runInTransaction {
            expense.requireSound(sharing)
            // Undoing the import it came with would delete it without its debts. From now on it is the user's own entry
            val entered = if (sharing == null) expense else expense.copy(importId = null)
            val previous = existing?.let {
                transactionRepository.getTransactionById(it.id)
                    ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND, "It was deleted in the meantime")
            }
            val had = previous?.let { debtsOf(it.id) }.orEmpty()
            val feeBefore = previous?.let { fees.of(it) }
            val lentBefore = had.mapNotNull { it.lentWith() }
            if (previous == null) {
                addTransaction(entered).getOrThrow()
            } else {
                updateTransaction(previous, entered, fee, received, isShared = true).getOrThrow()
            }
            val stored = current(entered.id)
            changeDebts(had, stored, sharing, descriptionBefore = previous?.description)
            if (previous != null) keepTick(previous, stored)
            SavedSharing(current(stored.id), debtsOf(stored.id), previous, had, lentBefore, feeBefore)
        }
    }

    private fun Transaction.requireSound(sharing: Sharing?) {
        val total = sharedTotal
        when (sharing) {
            null -> require(total == null) { "Nobody has a part of it" }
            is Sharing.PaidBy -> require(total != null && amount <= total && fromWalletId == null && personKey(sharing.person).isNotEmpty()) {
                "The user has more than there is, or a wallet has paid"
            }
            is Sharing.PaidByMe -> {
                val lent = sharing.friends.fold(BigDecimal.ZERO) { sum, friend -> sum + friend.amount }
                require(
                    total != null && fromWalletId != null && sharing.friends.isNotEmpty() && (amount + lent).compareTo(total) == 0 &&
                        sharing.friends.all { it.amount.signum() > 0 && personKey(it.person).isNotEmpty() }
                ) { "The parts are not the total" }
            }
        }
        require(sharing == null || type == TransactionType.EXPENSE) { "Only an expense is shared" }
    }

    /** Makes the debts what the [expense] says by now. */
    private suspend fun changeDebts(
        had: List<PersonDebtWithPayments>,
        expense: Transaction,
        sharing: Sharing?,
        descriptionBefore: String?
    ) {
        val direction = if (sharing is Sharing.PaidBy) DebtDirection.BORROWED else DebtDirection.LENT
        val wanted = when (sharing) {
            null -> emptyList()
            is Sharing.PaidBy -> listOf(FriendPart(sharing.person, expense.amount))
            is Sharing.PaidByMe -> sharing.friends
        }
        // The other way round, or in another currency, it is another debt
        val (same, others) = had.partition { it.debt.direction == direction && it.debt.currency == expense.originalCurrency }
        val changes = debtChanges(same, wanted)
        if (changes.paidMore.isNotEmpty() || others.any { it.payments.isNotEmpty() }) {
            throw DomainException(DomainError.SHARED_PART_PAID_BACK, "More was paid back than the new part")
        }
        (changes.removed + others).forEach { takeOut(it) }
        changes.kept.forEach { (debt, amount) -> change(debt, amount, expense, descriptionBefore) }
        // One after the other, so that they stay in the order in which they were entered
        val now = System.currentTimeMillis()
        changes.added.forEachIndexed { index, part -> add(part, direction, expense, now + index) }
    }

    private suspend fun add(part: FriendPart, direction: DebtDirection, expense: Transaction, now: Long) {
        val debt = PersonDebt(
            id = UUID.randomUUID().toString(), person = part.person, direction = direction, amount = part.amount,
            currency = expense.originalCurrency, description = expense.description, date = expense.timestamp,
            createdAt = now, updatedAt = now, expenseId = expense.id
        )
        val lent = if (direction == DebtDirection.LENT) lend(debt, expense) else null
        debtRepository.insertDebt(debt.copy(transactionId = lent?.id))
    }

    private suspend fun lend(debt: PersonDebt, expense: Transaction): Transaction {
        val lent = Transaction(
            id = UUID.randomUUID().toString(), amount = debt.amount, type = TransactionType.EXPENSE, description = debt.label,
            categoryId = SystemCategories.DEBT_LENT, fromWalletId = expense.fromWalletId, toWalletId = null,
            timestamp = expense.timestamp,
            // So it comes right below the expense in every list
            createdAt = expense.createdAt - 1,
            isChecked = expense.isChecked, debitCardId = expense.debitCardId
        )
        addTransaction(lent).getOrThrow()
        return lent
    }

    private suspend fun change(item: PersonDebtWithPayments, amount: BigDecimal, expense: Transaction, descriptionBefore: String?) {
        val debt = item.debt.copy(
            amount = amount, date = expense.timestamp, updatedAt = System.currentTimeMillis(),
            // What the user has written about the debt itself stays
            description = if (item.debt.description == descriptionBefore) expense.description else item.debt.description
        )
        debtRepository.updateDebt(debt)
        item.lentWith()?.let { lent ->
            rebook(
                lent,
                lent.copy(
                    amount = amount, description = debt.label, fromWalletId = expense.fromWalletId, timestamp = expense.timestamp,
                    debitCardId = expense.debitCardId, updatedAt = debt.updatedAt
                )
            )
        }
    }

    /**
     * The friend is not on the bill any more. The debt is only marked as deleted, so that its photos are kept as long as
     * those of a deleted transaction and [undo] finds them. It names no expense, or it would come back with that.
     */
    private suspend fun takeOut(item: PersonDebtWithPayments) {
        item.lentWith()?.let { deleteTransaction(it, fromDebt = true).getOrThrow() }
        debtRepository.updateDebt(item.debt.copy(expenseId = null, isDeleted = true, updatedAt = System.currentTimeMillis()))
    }

    /** For good, with its photos. */
    private suspend fun remove(item: PersonDebtWithPayments) {
        item.lentWith()?.let { deleteTransaction(it, fromDebt = true).getOrThrow() }
        debtRepository.deleteDebt(item.debt.id)
    }

    /** What was found at the bank was the whole bill, in this wallet and on this day. Who has which part of it makes no difference. */
    private suspend fun keepTick(before: Transaction, now: Transaction) {
        val isStillFound = before.isChecked && before.fromWalletId == now.fromWalletId && now.fromWalletId != null &&
            LocalDays.number(before.timestamp) == LocalDays.number(now.timestamp) &&
            (before.sharedTotal ?: before.amount).compareTo(now.sharedTotal ?: now.amount) == 0
        transactionRepository.setChecked(entriesAtBank(now), isStillFound)
    }

    /** The expense and what was lent with it: one line at the bank. */
    private suspend fun entriesAtBank(expense: Transaction): List<String> =
        listOf(expense.id) + debtsOf(expense.id).mapNotNull { it.debt.transactionId }

    /** Takes back what [save] has done, so that every balance and every debt is what it was before. */
    suspend fun undo(saved: SavedSharing): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val stored = transactionRepository.getTransactionById(saved.expense.id)
            // Deleted in the meantime: then there is nothing left to undo
            if (stored == null && saved.previous == null) return@runInTransaction
            val debts = debtsOf(saved.expense.id)
            if (stored == null || stored.updatedAt != saved.expense.updatedAt || debts != saved.debts) {
                throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It was changed again, or something was paid back")
            }
            if (saved.previous == null) {
                delete(stored).getOrThrow()
                return@runInTransaction
            }
            val before = saved.previousDebts.map { it.debt.id }.toSet()
            debts.filter { it.debt.id !in before }.forEach { remove(it) }
            fees.of(stored)?.let { fees.delete(it) }
            (saved.previousLent + saved.previous).forEach { putBack(it) }
            saved.previousFee?.let { fees.putBack(it) }
            saved.previousDebts.forEach {
                debtRepository.updateDebt(it.debt)
                // Cleared away in the meantime
                if (debtRepository.getById(it.debt.id) == null) debtRepository.insertDebt(it.debt)
            }
            if (saved.previousDebts.any { isOverpaid(it.debt.id) }) {
                throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "What was set off with it was paid in another way since")
            }
        }
    }

    /**
     * Whether more was paid back than there was, of this debt or of one it was set off against. While one of the two debts is
     * gone, what was set off does not count, and the other one can be paid.
     */
    private suspend fun isOverpaid(debtId: String): Boolean {
        val item = debtRepository.getById(debtId) ?: return false
        val others = item.payments.mapNotNull { debtRepository.getOtherHalf(it) }.mapNotNull { debtRepository.getById(it.debtId) }
        return (others + item).any { it.remaining.signum() < 0 }
    }

    /** Puts back a transaction the way it was stored, whether it was changed or deleted since. */
    private suspend fun putBack(before: Transaction) {
        val current = transactionRepository.getTransactionById(before.id)
        if (current == null && transactionRepository.getDeletedTransactionById(before.id) == null || !balanceUpdater.canReturn(before)) {
            throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It was cleared away, or its wallet is gone")
        }
        current?.let { balanceUpdater.reverse(it) }
        transactionRepository.updateTransaction(before)
        balanceUpdater.apply(before)
    }

    /**
     * Deletes any transaction, and a shared expense together with its debts and all that was lent and paid back. Returns what
     * [undoDelete] needs, or null when it was gone already.
     */
    suspend fun delete(transaction: Transaction): Result<DeletedTransaction?> = resultOf {
        transactionRunner.runInTransaction {
            val stored = transactionRepository.getTransactionById(transaction.id) ?: return@runInTransaction null
            if (stored.sharedTotal == null) return@runInTransaction deleteTransaction(stored).getOrThrow()
            debtsOf(stored.id).transactionIds().forEach { id ->
                // Gone when its wallet was deleted
                transactionRepository.getTransactionById(id)?.let { deleteTransaction(it, fromDebt = true).getOrThrow() }
            }
            debtRepository.markOfExpense(stored.id, isDeleted = true, System.currentTimeMillis())
            deleteTransaction(stored, isShared = true).getOrThrow()
        }
    }

    /** Brings back what [delete] has deleted. */
    suspend fun undoDelete(deletion: DeletedTransaction): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val expense = deletion.transaction
            // Already back: undoing twice must not count it twice
            if (transactionRepository.getTransactionById(expense.id) != null) return@runInTransaction
            if (!canComeBack(expense)) throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "Something else was paid in the meantime")
            undoDeleteTransaction(deletion).getOrThrow()
            if (expense.sharedTotal == null) return@runInTransaction
            deletedDebtsOf(expense.id).transactionIds().forEach { id ->
                // One whose wallet was deleted before has gone with that wallet, and stays away
                transactionRepository.getDeletedTransactionById(id)?.takeIf { balanceUpdater.canReturn(it) }
                    ?.let { undoDeleteTransaction(DeletedTransaction(it)).getOrThrow() }
            }
            debtRepository.markOfExpense(expense.id, isDeleted = false, System.currentTimeMillis())
        }
    }

    /**
     * Whether the debts of a deleted expense still fit. What was set off against another debt was open there while the expense
     * was gone. If that was paid in another way since, it would be paid twice.
     */
    suspend fun canComeBack(expense: Transaction): Boolean {
        if (expense.sharedTotal == null) return true
        val halves = deletedDebtsOf(expense.id).flatMap { it.payments }.mapNotNull { debtRepository.getOtherHalf(it) }
        return halves.groupBy { it.debtId }.all { (debtId, own) ->
            val open = debtRepository.getById(debtId)?.remaining
            open == null || own.fold(BigDecimal.ZERO) { sum, half -> sum + half.amount } <= open
        }
    }

    suspend fun deletedDebtsOf(expenseId: String): List<PersonDebtWithPayments> = debtRepository.getOfExpense(expenseId, deleted = true)

    /** Removes the debts of a deleted expense for good. The transactions are left to the caller. */
    suspend fun forgetDebtsOf(expenseId: String) = deletedDebtsOf(expenseId).forEach { debtRepository.deleteDebt(it.debt.id) }

    /**
     * What is open of this debt will never be paid. The money is spent all the same, by whoever has paid: a friend's part
     * becomes the user's own, and what the user does not have to pay back was no expense. What has been paid back stays.
     */
    suspend fun giveUp(debtId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val item = debtRepository.getById(debtId) ?: throw DomainException(DomainError.DEBT_NOT_FOUND, "This debt no longer exists")
            val expense = item.debt.expenseId?.let { transactionRepository.getTransactionById(it) }
                ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND, "The debt belongs to no expense")
            if (item.isSettled) throw DomainException(DomainError.DEBT_NOT_OPEN, "Everything was paid back")
            val isLent = item.debt.direction == DebtDirection.LENT
            val paid = item.paid
            if (!isLent && paid.signum() == 0) {
                delete(expense).getOrThrow()
                return@runInTransaction
            }
            val now = System.currentTimeMillis()
            if (paid.signum() == 0) {
                remove(item)
            } else {
                debtRepository.updateDebt(item.debt.copy(amount = paid, updatedAt = now))
                item.lentWith()?.let { rebook(it, it.copy(amount = paid, updatedAt = now)) }
            }
            val part = if (isLent) expense.amount + item.remaining else expense.amount - item.remaining
            val stillShared = !isLent || debtsOf(expense.id).isNotEmpty()
            rebook(expense, expense.withAmount(part).copy(sharedTotal = expense.sharedTotal.takeIf { stillShared }, updatedAt = now))
        }
    }

    /** With this amount, and the categories in the same proportion. */
    private suspend fun Transaction.withAmount(amount: BigDecimal): Transaction {
        if (parts.isEmpty()) return copy(amount = amount)
        val decimals = currencyRepository.getCurrencyByCode(originalCurrency)?.decimals ?: CurrencyDecimals.of(originalCurrency)
        val scaled = parts.zip(parts.map { it.amount }.inProportionTo(amount, decimals)) { part, now -> part.copy(amount = now) }
            .filter { it.amount.signum() > 0 }
        return copy(amount = amount, categoryId = scaled.first().categoryId, parts = scaled.takeIf { it.size > 1 }.orEmpty())
    }

    /** Stores [changed] in place of [stored], also in the balances. */
    private suspend fun rebook(stored: Transaction, changed: Transaction) {
        balanceUpdater.reverse(stored)
        val prepared = if (stored.fromWalletId == changed.fromWalletId) {
            balanceUpdater.withRecordedRate(changed, stored)
        } else {
            balanceUpdater.prepare(changed)
        }.requireStorable()
        transactionRepository.updateTransaction(prepared)
        balanceUpdater.apply(prepared)
    }

    private suspend fun current(id: String): Transaction = checkNotNull(transactionRepository.getTransactionById(id))

    /** The transaction with which a friend's part has left the wallet. Null when somebody else has paid. */
    private suspend fun PersonDebtWithPayments.lentWith(): Transaction? =
        debt.transactionId?.let { transactionRepository.getTransactionById(it) }
}

/** Everything that went through a wallet for these debts. */
internal fun List<PersonDebtWithPayments>.transactionIds(): List<String> =
    flatMap { item -> item.payments.map { it.transactionId } + item.debt.transactionId }.filterNotNull()
