package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface TransactionRepository {
    suspend fun getAllTransactions(): Flow<List<Transaction>>
    suspend fun getTransactionsByWallet(walletId: String): Flow<List<Transaction>>

    /** What the [filter] finds in all wallets, the newest first: at most [limit], or all of it. */
    suspend fun search(filter: TransactionFilter, limit: Int? = null): Flow<List<Transaction>>

    /** Of everything the [filter] finds, what a sum needs. Reads much less than [search]. */
    suspend fun amounts(filter: TransactionFilter): Flow<List<TransactionAmount>>
    suspend fun hasTransactions(walletId: String): Boolean
    suspend fun getTransactionById(id: String): Transaction?
    suspend fun insertTransaction(transaction: Transaction)
    suspend fun updateTransaction(transaction: Transaction)

    /** Ticks these transactions as found at the bank, or takes the tick away. Nothing else about them changes. */
    suspend fun setChecked(ids: Collection<String>, isChecked: Boolean) = ids.forEach { id ->
        getTransactionById(id)?.let { updateTransaction(it.copy(isChecked = isChecked, updatedAt = System.currentTimeMillis())) }
    }

    suspend fun deleteTransaction(id: String)
    suspend fun getDebtTransactions(): Flow<List<Transaction>>
    suspend fun settleDebt(debtTransactionId: String, settlementTransactionId: String)

    /** Marks a settled debt as open again (its settlement was deleted). */
    suspend fun reopenDebt(debtTransactionId: String)

    /** The debt that [settlementTransactionId] settled, if any. */
    suspend fun findDebtSettledBy(settlementTransactionId: String): Transaction?

    /** All non-deleted income and expense rows in the period, for reports. */
    suspend fun getIncomeAndExpensesBetween(startDate: Long, endDate: Long): List<Transaction>

    /** Everything that is dated in this time or was typed in during it. */
    suspend fun getEnteredBetween(startDate: Long, endDate: Long): List<Transaction> =
        getAllTransactions().first().filter { it.timestamp in startDate..endDate || it.createdAt in startDate..endDate }

    /** Soft-deletes the wallet's own income and expense rows. Transfers are left alone. */
    suspend fun deleteIncomeAndExpensesForWallet(walletId: String)
}