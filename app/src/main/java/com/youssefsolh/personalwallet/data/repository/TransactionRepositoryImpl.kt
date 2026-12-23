package com.youssefsolh.personalwallet.data.repository

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransactionRepositoryImpl @Inject constructor(
    private val transactionDao: TransactionDao,
    private val currentUserProvider: CurrentUserProvider
) : TransactionRepository {

    override suspend fun getAllTransactions(): Flow<List<Transaction>> {
        val userId = currentUserProvider.getCurrentUserId()
        return transactionDao.getAllTransactions(userId).toDomain()
    }

    override suspend fun getTransactionsByWallet(walletId: String): Flow<List<Transaction>> {
        val userId = currentUserProvider.getCurrentUserId()
        return transactionDao.getTransactionsByWallet(userId, walletId).toDomain()
    }

    override suspend fun getTransactionsByWalletFiltered(
        walletId: String,
        type: TransactionType?,
        categoryId: String?,
        startDate: Long?,
        endDate: Long?,
        searchQuery: String?,
        limit: Int?
    ): Flow<List<Transaction>> {
        val userId = currentUserProvider.getCurrentUserId()
        return transactionDao.getTransactionsByWalletFiltered(
            userId = userId,
            walletId = walletId,
            type = type?.name,
            categoryId = categoryId,
            startDate = startDate,
            endDate = endDate,
            searchQuery = searchQuery,
            limit = limit ?: TransactionDao.NO_LIMIT
        ).toDomain()
    }

    override suspend fun search(
        type: TransactionType?,
        startDate: Long?,
        searchQuery: String?,
        limit: Int?
    ): Flow<List<Transaction>> = transactionDao.search(
        userId = currentUserProvider.getCurrentUserId(),
        type = type?.name,
        startDate = startDate,
        searchQuery = searchQuery,
        limit = limit ?: TransactionDao.NO_LIMIT
    ).toDomain()

    override suspend fun hasTransactions(walletId: String): Boolean =
        transactionDao.hasTransactions(currentUserProvider.getCurrentUserId(), walletId)

    override suspend fun getTransactionById(id: String): Transaction? {
        val userId = currentUserProvider.getCurrentUserId()
        return transactionDao.getTransactionById(userId, id)?.toDomain()
    }

    override suspend fun insertTransaction(transaction: Transaction) {
        val userId = currentUserProvider.getCurrentUserId()
        transactionDao.insertTransaction(transaction.toEntity(userId))
    }

    override suspend fun updateTransaction(transaction: Transaction) {
        val userId = currentUserProvider.getCurrentUserId()
        transactionDao.updateTransaction(transaction.toEntity(userId))
    }

    override suspend fun deleteTransaction(id: String) {
        transactionDao.deleteTransaction(id, currentUserProvider.getCurrentUserId())
    }

    override suspend fun getDebtTransactions(): Flow<List<Transaction>> {
        val userId = currentUserProvider.getCurrentUserId()
        return transactionDao.getDebtTransactions(userId).toDomain()
    }

    override suspend fun settleDebt(debtTransactionId: String, settlementTransactionId: String) {
        transactionDao.settleDebt(debtTransactionId, settlementTransactionId, currentUserProvider.getCurrentUserId())
    }

    override suspend fun reopenDebt(debtTransactionId: String) {
        transactionDao.reopenDebt(debtTransactionId, currentUserProvider.getCurrentUserId())
    }

    override suspend fun findDebtSettledBy(settlementTransactionId: String): Transaction? {
        return transactionDao.findDebtSettledBy(currentUserProvider.getCurrentUserId(), settlementTransactionId)?.toDomain()
    }

    override suspend fun getIncomeAndExpensesBetween(startDate: Long, endDate: Long): List<Transaction> {
        return transactionDao.getIncomeAndExpensesBetween(currentUserProvider.getCurrentUserId(), startDate, endDate)
            .map { it.toDomain() }
    }

    override suspend fun deleteIncomeAndExpensesForWallet(walletId: String) {
        transactionDao.deleteIncomeAndExpensesForWallet(walletId, currentUserProvider.getCurrentUserId())
    }

    /** Off the main thread, where the screens collect: a long history takes a while to convert. */
    private fun Flow<List<TransactionEntity>>.toDomain(): Flow<List<Transaction>> =
        map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)
}
