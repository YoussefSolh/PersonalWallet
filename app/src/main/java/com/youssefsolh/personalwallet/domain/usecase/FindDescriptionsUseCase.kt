package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.util.DescriptionIndex
import com.youssefsolh.personalwallet.domain.util.withoutBookedBy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Finds the earlier descriptions that match what is being typed. They are read with the first
 * letter and then kept, so that the next letters are quick however long the history is.
 */
class FindDescriptionsUseCase @Inject constructor(
    private val history: EntryHistory,
    private val recurringRepository: RecurringTransactionRepository
) {
    private val reading = Mutex()
    private val known = mutableMapOf<TransactionType, DescriptionIndex>()

    suspend operator fun invoke(type: TransactionType, typed: String, now: Long): List<PastEntry> {
        if (type == TransactionType.TRANSFER || typed.isBlank()) return emptyList()
        return withContext(Dispatchers.Default) {
            reading.withLock { known.getOrPut(type) { read(type, now) } }.find(typed)
        }
    }

    private suspend fun read(type: TransactionType, now: Long) =
        DescriptionIndex(history.descriptions(type).withoutBookedBy(recurringRepository.getAll().first()), now)
}
