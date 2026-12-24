package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.dao.TransactionAmountRow
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionQuery
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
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

    override suspend fun search(filter: TransactionFilter, limit: Int?): Flow<List<Transaction>> {
        val query = TransactionQuery(currentUserProvider.getCurrentUserId(), filter)
        val rows = transactionDao.search(query.rows(limit))
        if (query.findsText) return rows.toDomain()
        return rows.map { all ->
            all.filter { filter.matchesText(it.description, it.categoryId) }.take(limit ?: Int.MAX_VALUE)
        }.toDomain()
    }

    override suspend fun amounts(filter: TransactionFilter): Flow<List<TransactionAmount>> {
        val query = TransactionQuery(currentUserProvider.getCurrentUserId(), filter)
        return transactionDao.amounts(query.amounts()).map { rows ->
            rows.filter { query.findsText || filter.matchesText(it.description, it.categoryId) }.map { it.toDomain() }
        }.flowOn(Dispatchers.Default)
    }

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

    override suspend fun getEnteredBetween(startDate: Long, endDate: Long): List<Transaction> =
        transactionDao.getEnteredBetween(currentUserProvider.getCurrentUserId(), startDate, endDate).map { it.toDomain() }

    override suspend fun deleteIncomeAndExpensesForWallet(walletId: String) {
        transactionDao.deleteIncomeAndExpensesForWallet(walletId, currentUserProvider.getCurrentUserId())
    }

    /** Off the main thread, where the screens collect: a long history takes a while to convert. */
    private fun Flow<List<TransactionEntity>>.toDomain(): Flow<List<Transaction>> =
        map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    private fun TransactionAmountRow.toDomain() = TransactionAmount(
        type = TransactionType.valueOf(type),
        amount = BigDecimal(amount),
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        currency = originalCurrency,
        destinationAmount = destinationAmount?.let { BigDecimal(it) }
    )
}
