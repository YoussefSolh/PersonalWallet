package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/**
 * The totals of the period before a report's period, to compare with.
 *
 * A period that is still going on is compared with the same days of the one before: the first
 * ten days of this month with the first ten of last month, not with all of it. They are whole
 * days, today included, so that the numbers don't change by the minute.
 */
class GetReportComparisonUseCase @Inject constructor(
    private val reportAmounts: ReportAmounts,
    private val getPeriods: GetPeriodsUseCase
) {

    /** [unit] is null for a custom range, which is compared with as many days before it, [walletIds] is null for all wallets. */
    suspend operator fun invoke(
        start: Long,
        end: Long,
        unit: ReportGranularity?,
        now: Long,
        walletIds: Set<String>? = null
    ): Result<PeriodTotals?> =
        resultOf {
            val previous = previousRange(start, end, unit)
            val inProgress = now in start until end
            val previousEnd = if (inProgress) {
                val daysSoFar = LocalDays.number(now) - LocalDays.number(start)
                // A shorter month ends before its same day has come
                minOf(LocalDays.end(LocalDays.number(previous.start) + daysSoFar), previous.end)
            } else {
                previous.end
            }
            val period = reportAmounts.load(previous.start, previousEnd, walletIds = walletIds)
            when {
                period.rows.isEmpty() -> null
                inProgress -> {
                    val soFar = reportAmounts.load(start, LocalDays.end(LocalDays.number(now)), walletIds = walletIds)
                    totalsOf(period, isPartial = true).copy(soFar = totalsOf(soFar, isPartial = true))
                }
                else -> totalsOf(period, isPartial = false)
            }
        }

    private fun totalsOf(period: ReportAmounts.Period, isPartial: Boolean) = PeriodTotals(
        income = period.sum(period.rows.filter { it.transaction.type == TransactionType.INCOME }),
        expense = period.sum(period.rows.filter { it.transaction.type == TransactionType.EXPENSE }),
        isPartial = isPartial
    )

    private suspend fun previousRange(start: Long, end: Long, unit: ReportGranularity?): ReportBuckets.Range =
        if (unit != null) {
            getPeriods().containing(start - 1, unit)
        } else {
            val firstDay = LocalDays.number(start)
            val days = LocalDays.number(end) - firstDay + 1
            ReportBuckets.Range(LocalDays.start(firstDay - days), start - 1)
        }
}
