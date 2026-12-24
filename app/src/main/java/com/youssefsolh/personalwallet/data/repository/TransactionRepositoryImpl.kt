package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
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
        return searching(searchQuery, limit) { pattern, rows ->
            transactionDao.getTransactionsByWalletFiltered(
                userId = userId,
                walletId = walletId,
                type = type?.name,
                categoryId = categoryId,
                startDate = startDate,
                endDate = endDate,
                searchPattern = pattern,
                limit = rows
            )
        }
    }

    override suspend fun search(
        type: TransactionType?,
        startDate: Long?,
        searchQuery: String?,
        limit: Int?
    ): Flow<List<Transaction>> {
        val userId = currentUserProvider.getCurrentUserId()
        return searching(searchQuery, limit) { pattern, rows ->
            transactionDao.search(
                userId = userId,
                type = type?.name,
                startDate = startDate,
                searchPattern = pattern,
                limit = rows
            )
        }
    }

    /**
     * Runs a query that can look for text. The database ignores upper and lower case only
     * for the letters A to Z, so for text with others ("кофе", "épicerie") it returns
     * everything and the matching is done here.
     */
    private fun searching(
        text: String?,
        limit: Int?,
        query: (pattern: String?, limit: Int) -> Flow<List<TransactionEntity>>
    ): Flow<List<Transaction>> {
        val rows = limit ?: TransactionDao.NO_LIMIT
        if (text == null || text.all { it.code < 128 }) {
            return query(text?.let { likePattern(it) }, rows).toDomain()
        }
        return query(null, TransactionDao.NO_LIMIT).map { all ->
            all.filter { it.description.contains(text, ignoreCase = true) }.take(limit ?: Int.MAX_VALUE)
        }.toDomain()
    }

    /** % and _ stand for other characters in a LIKE pattern; here they are meant as they are. */
    private fun likePattern(text: String): String = "%" + text.replace(Regex("[\\\\%_]")) { "\\" + it.value } + "%"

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
}
