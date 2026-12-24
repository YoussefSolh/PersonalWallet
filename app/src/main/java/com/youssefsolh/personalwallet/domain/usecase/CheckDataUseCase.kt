package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Looks after the data about once a month: is the database file sound, and is every balance what
 * the history of its wallet adds up to? The [CheckRecord] keeps the answers for Home to tell.
 */
class CheckDataUseCase @Inject constructor(
    private val maintenance: DataMaintenance,
    private val checkBalances: CheckBalancesUseCase,
    private val record: CheckRecord,
    @Background private val background: CoroutineDispatcher
) {
    /** Runs the check when it is due. After a failure it is due again the next time. */
    suspend operator fun invoke(now: Long): Result<Unit> = resultOf {
        val last = record.result.first()
        if (!isDue(last, now)) {
            // The user can see for how many days a deleted transaction is still kept, so this can't wait a month
            if (last?.isFileDamaged != true) withContext(background) { maintenance.clearDeleted(now) }
            return@resultOf
        }
        withContext(background) {
            val isSound = maintenance.tidyUp(now)
            // What a damaged file adds up to proves nothing
            val hasWrongBalances = isSound && checkBalances().getOrThrow().isNotEmpty()
            record.save(CheckResult(now, hasWrongBalances = hasWrongBalances, isFileDamaged = !isSound))
        }
    }

    companion object {
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000
        private const val DAYS_BETWEEN = 30

        /** Damage does not go away by itself, and the data is at risk until it does. */
        private const val DAYS_BETWEEN_WHEN_DAMAGED = 7

        fun isDue(last: CheckResult?, now: Long): Boolean {
            if (last == null) return true
            val days = if (last.isFileDamaged) DAYS_BETWEEN_WHEN_DAMAGED else DAYS_BETWEEN
            // A check in the future is one from before the clock was set back
            return now - last.time >= days * DAY_MILLIS || last.time > now
        }
    }
}
