package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.ReportEntryRow
import com.youssefsolh.personalwallet.data.local.dao.TransactionAmountRow
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionQuery
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.partsFromText
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.ReportEntry
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import com.youssefsolh.personalwallet.domain.util.requireMoments
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits

@OptIn(ExperimentalCoroutinesApi::class)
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
        return queries(filter).flatMapLatest { transactionDao.search(it.rows(limit)) }.toDomain()
    }

    /** The query for [filter], and another one when the text turns up in the note of another part. */
    private suspend fun queries(filter: TransactionFilter): Flow<TransactionQuery> {
        val userId = owner.id()
        if (filter.text.isEmpty()) return flowOf(TransactionQuery(userId, filter))
        return transactionDao.getNotes(userId)
            .map { rows -> rows.filter { TransactionQuery.hasInNotes(partsFromText(it.parts), filter.text) }.map { it.id }.toSet() }
            .distinctUntilChanged()
            .map { TransactionQuery(userId, filter, idsByNote = it) }
            .flowOn(Dispatchers.Default)
    }

    override suspend fun amounts(filter: TransactionFilter): Flow<List<TransactionAmount>> {
        return queries(filter).flatMapLatest { transactionDao.amounts(it.amounts()) }.map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)
    }

    override suspend fun hasTransactions(walletId: String): Boolean =
        transactionDao.hasTransactions(owner.id(), walletId)

    override suspend fun getTransactionById(id: String): Transaction? {
        val userId = owner.id()
        return transactionDao.getTransactionById(userId, id)?.toDomain()
    }

    override suspend fun getDeletedTransactionById(id: String): Transaction? =
        transactionDao.getDeletedTransactionById(owner.id(), id)?.toDomain()

    override suspend fun isInterestOfLoan(id: String): Boolean = transactionDao.isInterestOfLoan(owner.id(), id)

    override suspend fun insertTransaction(transaction: Transaction) {
        transaction.requireWithinLimits()
        val userId = owner.id()
        transactionDao.insertTransaction(transaction.toEntity(userId))
    }

    override suspend fun updateTransaction(transaction: Transaction) {
        // Its amounts are up to the use cases: one from before there was a limit can still be deleted
        if (!transaction.isDeleted) transaction.requireMoments()
        val userId = owner.id()
        transactionDao.updateTransaction(transaction.toEntity(userId))
    }

    override suspend fun setChecked(ids: Collection<String>, isChecked: Boolean) {
        val userId = owner.id()
        ids.chunked(MAX_VALUES).forEach { transactionDao.setChecked(it, isChecked, userId) }
    }

    override suspend fun findFeeOf(transferId: String): Transaction? =
        transactionDao.findFeeOf(owner.id(), transferId)?.toDomain()

    override suspend fun partDeletedFrom(walletId: String) =
        // Nobody knows a wallet with this id, as after deleting it
        transactionDao.sendDeletedElsewhere(walletId, newWalletId = UUID.randomUUID().toString(), userId = owner.id())

    override suspend fun removeDeleted(ids: Collection<String>) {
        val userId = owner.id()
        ids.chunked(MAX_VALUES).forEach { transactionDao.removeDeleted(it, userId) }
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
        val entries = rows.map { it.toDomain() }
        return if (categoryIds == null) entries else entries.filter { it.parts.isEmpty() || it.parts.any { part -> part.categoryId in categoryIds } }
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
        originalCurrency = originalCurrency,
        parts = partsFromText(parts)
    )

    private fun TransactionAmountRow.toDomain() = TransactionAmount(
        type = TransactionType.valueOf(type),
        amount = BigDecimal(amount),
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        currency = originalCurrency,
        destinationAmount = destinationAmount?.let { BigDecimal(it) },
        timestamp = timestamp,
        isChecked = isChecked,
        parts = partsFromText(parts)
    )

    private companion object {
        /** Older Androids allow 999 values in one statement. */
        const val MAX_VALUES = 900
    }
}
