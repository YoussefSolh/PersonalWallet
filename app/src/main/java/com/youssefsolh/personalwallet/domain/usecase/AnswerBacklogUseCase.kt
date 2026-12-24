package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** The dates that were skipped together: for each rule by its id, the number it was at and the one it is at now. */
data class SkippedDates(val byRule: Map<String, Pair<Int, Int>>, val lastWork: Long?)

/**
 * One answer to everything that waits because the app has not done its daily work for a long time.
 * Bills that ask each time are not among it: whoever wants to be asked about one looks at its amount.
 */
class AnswerBacklogUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val addDueTransactions: AddDueTransactionsUseCase,
    private val transactionRunner: TransactionRunner,
    private val dailyWork: DailyWorkStore
) {
    /** The clock is right. Returns how many transactions were added. */
    suspend fun addAll(now: Long): Result<Int> = resultOf {
        noteWork(now)
        addDueTransactions(now).getOrThrow()
    }

    /** Leaves out every date that has come, all of them or none. */
    suspend fun skipAll(now: Long): Result<SkippedDates> = resultOf {
        val lastWork = dailyWork.times.first().last
        val skipped = transactionRunner.runInTransaction {
            recurringRepository.getAll().first().filter { !it.asksFirst && it.isDue(now) }.associate { rule ->
                var next = rule.copy(nextIndex = rule.nextIndex + 1, updatedAt = now)
                while (next.isDue(now)) next = next.copy(nextIndex = next.nextIndex + 1)
                recurringRepository.update(next)
                rule.id to (rule.nextIndex to next.nextIndex)
            }
        }
        noteWork(now)
        SkippedDates(skipped, lastWork)
    }

    /** Takes back [skipAll], except for a rule that has gone on since. */
    suspend fun undoSkipAll(skipped: SkippedDates, now: Long): Result<Unit> = resultOf {
        // First, or the dates could be added in between
        dailyWork.save(dailyWork.times.first().copy(last = skipped.lastWork))
        transactionRunner.runInTransaction {
            for ((id, numbers) in skipped.byRule) {
                val (before, after) = numbers
                val rule = recurringRepository.getById(id)?.takeIf { it.nextIndex == after } ?: continue
                recurringRepository.update(rule.copy(nextIndex = before, updatedAt = now))
            }
        }
    }

    private suspend fun noteWork(now: Long) = dailyWork.save(dailyWork.times.first().copy(last = now))
}
