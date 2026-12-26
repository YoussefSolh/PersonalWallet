package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.ReportEntry
import com.youssefsolh.personalwallet.domain.model.TagChange
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.TagsInUse
import com.youssefsolh.personalwallet.domain.util.usedTags
import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * In-memory stand-in for the Room-backed repositories. [runner] snapshots state and
 * restores it if the block throws, mirroring a rolled-back database transaction.
 */
class InMemoryWalletStore {
    val wallets = linkedMapOf<String, Wallet>()
    val transactions = linkedMapOf<String, Transaction>()
    val currencies = linkedMapOf<String, Currency>()

    val debitCards = FakeDebitCards()

    /** When set, the next wallet update throws (simulates a failure mid-transaction). */
    var failNextWalletUpdate = false

    /** When set to n > 0, the n-th wallet update from now throws. */
    var failWalletUpdateAfter = 0

    fun addWallet(id: String, balance: String, currency: String = "USD") {
        wallets[id] = Wallet(
            id = id,
            name = id,
            balance = BigDecimal(balance),
            currency = currency,
            currencySymbol = currency,
            currencyDecimals = currencies[currency]?.decimals ?: 2
        )
    }

    fun addCurrency(code: String, rateToDefault: String, isDefault: Boolean = false, decimals: Int = 2) {
        currencies[code] = Currency(
            code = code,
            name = code,
            symbol = code,
            exchangeRateToDefault = BigDecimal(rateToDefault),
            isDefault = isDefault,
            decimals = decimals
        )
    }

    fun balanceOf(walletId: String): BigDecimal = wallets.getValue(walletId).balance

    val runner = object : TransactionRunner {
        override suspend fun <R> runInTransaction(block: suspend () -> R): R {
            val walletSnapshot = LinkedHashMap(wallets)
            val transactionSnapshot = LinkedHashMap(transactions)
            val recurringSnapshot = LinkedHashMap(recurring)
            val debtSnapshot = LinkedHashMap(personDebts)
            val paymentSnapshot = LinkedHashMap(debtPayments)
            try {
                return block()
            } catch (e: Throwable) {
                wallets.clear(); wallets.putAll(walletSnapshot)
                transactions.clear(); transactions.putAll(transactionSnapshot)
                recurring.clear(); recurring.putAll(recurringSnapshot)
                personDebts.clear(); personDebts.putAll(debtSnapshot)
                debtPayments.clear(); debtPayments.putAll(paymentSnapshot)
                throw e
            }
        }
    }

    val walletRepository = object : WalletRepository {
        override suspend fun getAllWallets(): Flow<List<Wallet>> = flowOf(wallets.values.filter { !it.isDeleted })
        override suspend fun getWalletById(id: String): Wallet? = wallets[id]?.takeIf { !it.isDeleted }
        override suspend fun insertWallet(wallet: Wallet) { wallets[wallet.id] = wallet }
        override suspend fun updateWallet(wallet: Wallet) {
            if (failWalletUpdateAfter > 0 && --failWalletUpdateAfter == 0) {
                failNextWalletUpdate = true
            }
            if (failNextWalletUpdate) {
                failNextWalletUpdate = false
                throw IllegalStateException("simulated failure")
            }
            wallets[wallet.id] = wallet
        }
        override suspend fun deleteWallet(id: String) {
            wallets[id]?.let { wallets[id] = it.copy(isDeleted = true) }
        }
    }

    val transactionRepository = object : TransactionRepository {
        private fun active() = transactions.values.filter { !it.isDeleted }
        override suspend fun getAllTransactions(): Flow<List<Transaction>> = flowOf(active())
        override suspend fun getTransactionsByWallet(walletId: String): Flow<List<Transaction>> =
            flowOf(active().filter { it.fromWalletId == walletId || it.toWalletId == walletId })
        override suspend fun search(filter: TransactionFilter, limit: Int?): Flow<List<Transaction>> =
            flowOf(
                (if (filter.deletedSince == null) active() else transactions.values.filter { it.isDeleted })
                    .filter(filter::matches).sortedByDescending { it.timestamp }.take(limit ?: Int.MAX_VALUE)
            )
        override suspend fun amounts(filter: TransactionFilter): Flow<List<TransactionAmount>> =
            flowOf(
                active().filter(filter::matches).map {
                    TransactionAmount(
                        it.type, it.amount, it.fromWalletId, it.toWalletId, it.originalCurrency, it.destinationAmount, it.timestamp, it.isChecked, it.parts
                    )
                }
            )
        override suspend fun hasTransactions(walletId: String): Boolean =
            active().any { it.fromWalletId == walletId || it.toWalletId == walletId }
        override suspend fun getTransactionById(id: String): Transaction? = transactions[id]?.takeIf { !it.isDeleted }
        override suspend fun getDeletedTransactionById(id: String): Transaction? = transactions[id]?.takeIf { it.isDeleted }
        override suspend fun isInterestOfLoan(id: String): Boolean = false
        override suspend fun insertTransaction(transaction: Transaction) { transactions[transaction.id] = transaction }
        override suspend fun updateTransaction(transaction: Transaction) { transactions[transaction.id] = transaction }
        override suspend fun partDeletedFrom(walletId: String) {
            transactions.values.filter { it.isDeleted && it.type == TransactionType.TRANSFER && it.toWalletId == walletId }.forEach {
                transactions[it.id] = it.copy(toWalletId = "gone")
            }
        }
        override suspend fun removeDeleted(ids: Collection<String>) {
            transactions.values.removeAll { it.isDeleted && it.id in ids }
        }
        override suspend fun setChecked(ids: Collection<String>, isChecked: Boolean) = ids.forEach { id ->
            transactions[id]?.let { transactions[id] = it.copy(isChecked = isChecked) }
        }
        override suspend fun findFeeOf(transferId: String): Transaction? =
            active().firstOrNull { it.isTransferFee && it.relatedTransactionId == transferId }
        override suspend fun getDebtTransactions(): Flow<List<Transaction>> =
            flowOf(active().filter { it.isDebt && !it.debtSettled })
        override suspend fun settleDebt(debtTransactionId: String, settlementTransactionId: String) {
            transactions[debtTransactionId]?.let {
                transactions[debtTransactionId] = it.copy(debtSettled = true, relatedTransactionId = settlementTransactionId)
            }
        }
        override suspend fun reopenDebt(debtTransactionId: String) {
            transactions[debtTransactionId]?.let {
                transactions[debtTransactionId] = it.copy(debtSettled = false, relatedTransactionId = null)
            }
        }
        override suspend fun findDebtSettledBy(settlementTransactionId: String): Transaction? =
            active().firstOrNull { it.isDebt && it.relatedTransactionId == settlementTransactionId }
        override suspend fun getIncomeAndExpensesBetween(startDate: Long, endDate: Long, categoryIds: Set<String>?): List<ReportEntry> =
            active().filter { categoryIds == null || it.shares.any { part -> part.categoryId in categoryIds } }.filter {
                (it.type == com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME ||
                    it.type == com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE) &&
                    it.timestamp in startDate..endDate
            }.map { ReportEntry(it.type, it.amount, it.categoryId, it.fromWalletId, it.toWalletId, it.timestamp, it.originalCurrency, it.parts) }
        override suspend fun deleteIncomeAndExpensesForWallet(walletId: String) {
            active().filter {
                it.type != com.youssefsolh.personalwallet.domain.model.TransactionType.TRANSFER &&
                    (it.fromWalletId == walletId || it.toWalletId == walletId)
            }.forEach { transactions[it.id] = it.copy(isDeleted = true) }
        }
    }

    val tagRepository = object : TagRepository {
        override suspend fun observeTags(): Flow<List<UsedTag>> =
            flowOf(transactions.values.filter { !it.isDeleted && it.tags.isNotEmpty() }.map { TagsInUse(it.tags, 1, it.timestamp) }.usedTags())
        override suspend fun getTagsOfTransactions() = transactions.values.filter { it.tags.isNotEmpty() }.associate { it.id to it.tags }
        override suspend fun change(changes: List<TagChange>) = changes.forEach { change ->
            transactions[change.transactionId]?.takeIf { it.tags == change.before }?.let { transactions[it.id] = it.copy(tags = change.after) }
        }
    }

    val recurring = linkedMapOf<String, RecurringTransaction>()

    val recurringRepository = object : RecurringTransactionRepository {
        override suspend fun getAll(): Flow<List<RecurringTransaction>> = flowOf(recurring.values.toList())
        override suspend fun getById(id: String): RecurringTransaction? = recurring[id]
        override suspend fun insert(rule: RecurringTransaction) { recurring[rule.id] = rule }
        override suspend fun update(rule: RecurringTransaction) { recurring[rule.id] = rule }
        override suspend fun delete(id: String) { recurring.remove(id) }
    }

    val personDebts = linkedMapOf<String, PersonDebt>()
    val debtPayments = linkedMapOf<String, DebtPayment>()

    val personDebtRepository = object : PersonDebtRepository {
        private fun withPayments(debt: PersonDebt) =
            PersonDebtWithPayments(debt, debtPayments.values.filter { it.debtId == debt.id && counts(it) })

        /** What was set off counts as long as the debt with the other half is there. */
        private fun counts(payment: DebtPayment) = payment.setOffId == null || otherHalf(payment)?.let { personDebts[it.debtId]?.isDeleted } == false
        private fun otherHalf(payment: DebtPayment) =
            debtPayments.values.firstOrNull { payment.setOffId != null && it.setOffId == payment.setOffId && it.id != payment.id }
        override suspend fun getOtherHalf(payment: DebtPayment): DebtPayment? = otherHalf(payment)
        override suspend fun getAll(): Flow<List<PersonDebtWithPayments>> = flowOf(personDebts.values.filterNot { it.isDeleted }.map { withPayments(it) })
        override suspend fun getById(id: String): PersonDebtWithPayments? =
            personDebts[id]?.takeUnless { it.isDeleted }?.let { withPayments(it) }
        override suspend fun getOfExpense(expenseId: String, deleted: Boolean): List<PersonDebtWithPayments> =
            personDebts.values.filter { it.expenseId == expenseId && it.isDeleted == deleted }.map { withPayments(it) }
        override suspend fun markOfExpense(expenseId: String, isDeleted: Boolean, time: Long) = personDebts.values
            .filter { it.expenseId == expenseId && it.isDeleted != isDeleted }.toList()
            .forEach { personDebts[it.id] = it.copy(isDeleted = isDeleted, updatedAt = time) }
        override suspend fun insertDebt(debt: PersonDebt) { personDebts[debt.id] = debt }
        override suspend fun updateDebt(debt: PersonDebt) { personDebts[debt.id] = debt }
        override suspend fun deleteDebt(id: String) {
            personDebts.remove(id)
            val setOff = debtPayments.values.filter { it.debtId == id }.mapNotNull { it.setOffId }
            debtPayments.values.removeAll { it.setOffId in setOff }
            debtPayments.values.removeAll { it.debtId == id }
        }
        override suspend fun insertPayment(payment: DebtPayment) { debtPayments[payment.id] = payment }
        override suspend fun deletePayment(id: String) { debtPayments.remove(id) }
    }

    val currencyRepository = object : CurrencyRepository {
        override fun getAllCurrencies(): Flow<List<Currency>> = flowOf(currencies.values.toList())
        override fun getDefaultCurrency(): Flow<Currency?> = flowOf(currencies.values.firstOrNull { it.isDefault })
        override suspend fun getDefaultCurrencySync(): Currency? = currencies.values.firstOrNull { it.isDefault }
        override suspend fun getCurrencyByCode(code: String): Currency? = currencies[code]
        override suspend fun insertCurrency(currency: Currency) { currencies[currency.code] = currency }
        override suspend fun updateCurrency(currency: Currency) { currencies[currency.code] = currency }
        override suspend fun deleteCurrency(code: String): Result<Unit> {
            currencies.remove(code)
            return Result.success(Unit)
        }
    }
}
