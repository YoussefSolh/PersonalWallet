package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.withoutBookedBy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What the user usually writes down, for the first look at a new entry's form. */
class GetEntryHabitsUseCase @Inject constructor(
    private val history: EntryHistory,
    private val recurringRepository: RecurringTransactionRepository
) {
    suspend operator fun invoke(now: Long): EntryHabits {
        val latest = history.latest(LATEST)
        val rules = recurringRepository.getAll().first()
        return withContext(Dispatchers.Default) { EntryHabits(latest.withoutBookedBy(rules), now) }
    }

    private companion object {
        /** Two months for someone who writes down ten entries a day, and a year for most people. */
        const val LATEST = 600
    }
}
