package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.dao.EntryHistoryDao
import com.youssefsolh.personalwallet.data.local.dao.PastEntryRow
import com.youssefsolh.personalwallet.data.local.dao.toDomain
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class EntryHistoryImpl @Inject constructor(
    private val dao: EntryHistoryDao,
    private val currentUserProvider: CurrentUserProvider
) : EntryHistory {

    override suspend fun latest(limit: Int): List<PastEntry> =
        dao.getLatest(currentUserProvider.getCurrentUserId(), SystemCategories.ids, limit).toDomain()

    override suspend fun descriptions(type: TransactionType): List<PastEntry> =
        dao.getDescriptions(currentUserProvider.getCurrentUserId(), type.name, SystemCategories.ids).toDomain()

    /** Off the main thread: there can be thousands of descriptions. */
    private suspend fun List<PastEntryRow>.toDomain(): List<PastEntry> =
        withContext(Dispatchers.Default) { mapNotNull { it.toDomain() } }
}
