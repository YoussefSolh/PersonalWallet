package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface TransactionRepository {
    suspend fun getAllTransactions(): Flow<List<Transaction>>
    suspend fun getTransactionsByWallet(walletId: String): Flow<List<Transaction>>
    suspend fun getTransactionsByWalletFiltered(
        walletId: String,
        type: TransactionType? = null,
        categoryId: String? = null,
        startDate: Long? = null,
        endDate: Long? = null,
        searchQuery: String? = null,
        /** At most this many, the newest; null for all of them. */
        limit: Int? = null
    ): Flow<List<Transaction>>

    /** The user's transactions in all wallets, newest first. */
    suspend fun search(
        type: TransactionType? = null,
        startDate: Long? = null,
        searchQuery: String? = null,
        limit: Int? = null
    ): Flow<List<Transaction>>
    suspend fun hasTransactions(walletId: String): Boolean
    suspend fun getTransactionById(id: String): Transaction?
    suspend fun insertTransaction(transaction: Transaction)
    suspend fun updateTransaction(transaction: Transaction)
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