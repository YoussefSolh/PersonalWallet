package com.youssefsolh.personalwallet.data.exporting

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.ExportDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.domain.exporting.ExportRepository
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExportRepositoryImpl @Inject constructor(
    private val dao: ExportDao,
    private val attachmentDao: AttachmentDao,
    private val owner: DataOwner
) : ExportRepository {

    override suspend fun getWalletsEvenIfDeleted(): List<Wallet> = dao.getWalletsEvenIfDeleted(owner.id()).map { it.toDomain() }

    override suspend fun countTransactions(start: Long): Int = dao.countTransactions(owner.id(), start)

    override suspend fun getTransactions(start: Long, after: Transaction?, limit: Int): List<Transaction> =
        // Every id comes after an empty one
        dao.getTransactionsAfter(owner.id(), after?.timestamp ?: start, after?.id.orEmpty(), limit).map { it.toDomain() }

    override suspend fun getWalletsOf(transactionIds: List<String>): Map<String, String> {
        val userId = owner.id()
        return transactionIds.chunked(MAX_VALUES).flatMap { dao.getWalletsOf(userId, it) }
            .mapNotNull { row -> row.walletId?.let { row.id to it } }.toMap()
    }

    override suspend fun getPhotos(): List<Attachment> = attachmentDao.getAll(owner.id()).first().map { it.toDomain() }

    private companion object {
        /** Older Androids allow 999 values in one statement. */
        const val MAX_VALUES = 900
    }
}
