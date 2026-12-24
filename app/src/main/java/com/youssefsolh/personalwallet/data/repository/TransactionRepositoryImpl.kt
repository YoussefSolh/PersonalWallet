package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.ReportEntryRow
import com.youssefsolh.personalwallet.data.local.dao.TransactionAmountRow
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionQuery
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.ReportEntry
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
    private val owner: DataOwner
) : TransactionRepository {

    override suspend fun getAllTransactions(): Flow<List<Transaction>> {
        val userId = owner.id()
        return transactionDao.getAllTransactions(userId).toDomain()
    }

    override suspend fun getTransactionsByWallet(walletId: String): Flow<List<Transaction>> {
        val userId = owner.id()
        return transactionDao.getTransactionsByWallet(userId, walletId).toDomain()
    }

    override suspend fun search(filter: TransactionFilter, limit: Int?): Flow<List<Transaction>> {
        val query = TransactionQuery(owner.id(), filter)
        return transactionDao.search(query.rows(limit)).toDomain()
    }

    override suspend fun amounts(filter: TransactionFilter): Flow<List<TransactionAmount>> {
        val query = TransactionQuery(owner.id(), filter)
        return transactionDao.amounts(query.amounts()).map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)
    }

    override suspend fun hasTransactions(walletId: String): Boolean =
        transactionDao.hasTransactions(owner.id(), walletId)

    override suspend fun getTransactionById(id: String): Transaction? {
        val userId = owner.id()
        return transactionDao.getTransactionById(userId, id)?.toDomain()
    }

    override suspend fun insertTransaction(transaction: Transaction) {
        val userId = owner.id()
        transactionDao.insertTransaction(transaction.toEntity(userId))
    }

    override suspend fun updateTransaction(transaction: Transaction) {
        val userId = owner.id()
        transactionDao.updateTransaction(transaction.toEntity(userId))
    }

    override suspend fun deleteTransaction(id: String) {
        transactionDao.deleteTransaction(id, owner.id())
    }

    override suspend fun getDebtTransactions(): Flow<List<Transaction>> {
        val userId = owner.id()
        return transactionDao.getDebtTransactions(userId).toDomain()
    }

    override suspend fun settleDebt(debtTransactionId: String, settlementTransactionId: String) {
        transactionDao.settleDebt(debtTransactionId, settlementTransactionId, owner.id())
    }

    override suspend fun reopenDebt(debtTransactionId: String) {
        transactionDao.reopenDebt(debtTransactionId, owner.id())
    }

    override suspend fun findDebtSettledBy(settlementTransactionId: String): Transaction? {
        return transactionDao.findDebtSettledBy(owner.id(), settlementTransactionId)?.toDomain()
    }

    override suspend fun getIncomeAndExpensesBetween(startDate: Long, endDate: Long, categoryIds: Set<String>?): List<ReportEntry> {
        val rows = if (categoryIds == null) {
            transactionDao.getIncomeAndExpensesBetween(owner.id(), startDate, endDate)
        } else {
            transactionDao.getIncomeAndExpensesOf(categoryIds, owner.id(), startDate, endDate)
        }
        return rows.map { it.toDomain() }
    }

    override suspend fun getEnteredBetween(startDate: Long, endDate: Long): List<Transaction> =
        transactionDao.getEnteredBetween(owner.id(), startDate, endDate).map { it.toDomain() }

    override suspend fun deleteIncomeAndExpensesForWallet(walletId: String) {
        transactionDao.deleteIncomeAndExpensesForWallet(walletId, owner.id())
    }

    /** Off the main thread, where the screens collect: a long history takes a while to convert. */
    private fun Flow<List<TransactionEntity>>.toDomain(): Flow<List<Transaction>> =
        map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    private fun ReportEntryRow.toDomain() = ReportEntry(
        type = TransactionType.valueOf(type),
        amount = BigDecimal(amount),
        categoryId = categoryId,
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        timestamp = timestamp,
        originalCurrency = originalCurrency
    )

    private fun TransactionAmountRow.toDomain() = TransactionAmount(
        type = TransactionType.valueOf(type),
        amount = BigDecimal(amount),
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        currency = originalCurrency,
        destinationAmount = destinationAmount?.let { BigDecimal(it) }
    )
}
