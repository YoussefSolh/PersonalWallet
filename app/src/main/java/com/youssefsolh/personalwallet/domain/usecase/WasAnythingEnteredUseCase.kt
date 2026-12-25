package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Whether the user has written down anything today: something dated today, or something typed in
 * today for another day. A bill that was answered counts, what the app added by itself does not.
 */
class WasAnythingEnteredUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val recurringRepository: RecurringTransactionRepository
) {
    suspend operator fun invoke(now: Long): Result<Boolean> = resultOf {
        val today = LocalDays.number(now)
        val entries = transactionRepository.getEnteredBetween(LocalDays.start(today), LocalDays.end(today))
        // An entry from a rule has the date of the rule to the millisecond. A purchase in instalments was typed in, though
        val dates = recurringRepository.getAll().first().filterNot { it.asksFirst }.flatMap { rule ->
            (maxOf(if (rule.instalmentTotal == null) 0 else 1, rule.nextIndex - MAX_DATES) until rule.nextIndex).map(rule::dateOf)
        }.toSet()
        entries.any { it.timestamp !in dates }
    }

    private companion object {
        /** So many a rule may have caught up on today. */
        const val MAX_DATES = 1_000
    }
}
