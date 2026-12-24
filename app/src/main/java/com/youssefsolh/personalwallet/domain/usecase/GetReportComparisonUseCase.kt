package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/**
 * The totals of the period before a report's period, to compare with.
 *
 * A period that is still going on is compared with the same stretch of the one before:
 * ten days of this month against ten days of last month, not against all of it.
 */
class GetReportComparisonUseCase @Inject constructor(private val reportAmounts: ReportAmounts) {

    /** [unit] is null for a custom range, which is compared with as many days before it. */
    suspend operator fun invoke(start: Long, end: Long, unit: ReportGranularity?, now: Long): Result<PeriodTotals?> =
        resultOf {
            val previous = previousRange(start, end, unit)
            val inProgress = now in start until end
            val previousEnd = if (inProgress) minOf(previous.start + (now - start), previous.end) else previous.end
            val period = reportAmounts.load(previous.start, previousEnd)
            val rows = period.rows
            if (rows.isEmpty()) {
                null
            } else {
                PeriodTotals(
                    income = period.sum(rows.filter { it.transaction.type == TransactionType.INCOME }),
                    expense = period.sum(rows.filter { it.transaction.type == TransactionType.EXPENSE }),
                    isPartial = inProgress
                )
            }
        }

    private fun previousRange(start: Long, end: Long, unit: ReportGranularity?): ReportBuckets.Range =
        if (unit != null) {
            ReportBuckets.unitContaining(start - 1, unit)
        } else {
            // Whole days, so that a change of the clocks in between does not shift the range
            val days = ((end - start + DAY_MILLIS / 2) / DAY_MILLIS).coerceAtLeast(1)
            val firstDay = ReportBuckets.unitContaining(start - days * DAY_MILLIS + DAY_MILLIS / 2, ReportGranularity.DAY)
            ReportBuckets.Range(firstDay.start, start - 1)
        }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
