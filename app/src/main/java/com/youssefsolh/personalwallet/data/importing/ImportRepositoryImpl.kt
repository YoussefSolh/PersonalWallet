package com.youssefsolh.personalwallet.data.importing

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.ImportDao
import com.youssefsolh.personalwallet.data.local.dao.SavedEntryRow
import com.youssefsolh.personalwallet.data.local.entity.partsFromText
import com.youssefsolh.personalwallet.data.local.entity.tagsFromText
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.importing.ImportRepository
import com.youssefsolh.personalwallet.domain.importing.ImportState
import com.youssefsolh.personalwallet.domain.importing.SavedEntry
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits

@Singleton
class ImportRepositoryImpl @Inject constructor(
    private val dao: ImportDao,
    private val owner: DataOwner
) : ImportRepository {

    private suspend fun userId() = owner.id()

    override suspend fun getEntriesBetween(start: Long, end: Long): List<SavedEntry> =
        dao.getEntriesBetween(userId(), start, end).map { it.toDomain() }

    override suspend fun insertTransactions(transactions: List<Transaction>) {
        transactions.forEach { it.requireWithinLimits() }
        val userId = userId()
        dao.insertTransactions(transactions.map { it.toEntity(userId) })
    }

    override suspend fun getEntriesOf(importId: String): List<SavedEntry> = dao.getEntriesOf(userId(), importId).map { it.toDomain() }

    override suspend fun getStateOf(importId: String): ImportState? =
        dao.countEntriesOf(userId(), importId).takeIf { it.written > 0 }?.let { ImportState(count = it.existing, changed = it.changed) }

    override suspend fun hasWallets(ids: Collection<String>): Boolean {
        val userId = userId()
        return ids.chunked(MAX_VALUES).sumOf { dao.countWallets(userId, it) } == ids.size
    }

    override suspend fun getTags(): List<String> = dao.getTags(userId()).flatMap { tagsFromText(it) }

    override suspend fun deleteEntriesOf(importId: String) = dao.deleteEntriesOf(userId(), importId)

    override suspend fun deleteUnusedWallets(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val userId = userId()
        val used = dao.getUsedWalletIds(userId).toSet()
        ids.filterNot { it in used }.chunked(MAX_VALUES).forEach { dao.deleteWallets(userId, it) }
    }

    override suspend fun deleteUnusedCategories(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val userId = userId()
        // A main category stays when one below it does, so those without any go first
        repeat(2) {
            val used = dao.getUsedCategoryIds(userId).toSet()
            ids.filterNot { it in used }.chunked(MAX_VALUES).forEach { dao.deleteCategories(userId, it) }
        }
    }

    override suspend fun deleteUnusedCurrencies(codes: Collection<String>) = codes.forEach { dao.deleteUnusedCurrency(it) }

    private fun SavedEntryRow.toDomain() = SavedEntry(
        id = id,
        time = timestamp,
        type = TransactionType.valueOf(type),
        amount = BigDecimal(amount),
        destinationAmount = destinationAmount?.let { BigDecimal(it) },
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        description = description,
        parts = partsFromText(parts),
        ownPart = ownPart?.let { BigDecimal(it) },
        currency = currency
    )

    private companion object {
        /** Older Androids allow 999 values in one statement. */
        const val MAX_VALUES = 900
    }
}
