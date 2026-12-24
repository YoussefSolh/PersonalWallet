package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

/** What was spent in a month that is still going on, next to the same days of the month before. */
data class MonthSpending(
    /** In the whole month, with what is written down for a later day of it. */
    val spent: BigDecimal,
    /** Null when nothing was spent on those days, so that there is nothing to compare with. */
    val spentBefore: BigDecimal?,
    val unit: MoneyUnit,
    /** The currencies whose spending is missing, because they have no exchange rate. */
    val withoutRate: List<String> = emptyList(),
    /** Up to today: on the days that [spentBefore] is about. */
    val spentSoFar: BigDecimal = spent
)

/** The same numbers as in the report of the month, see [GetReportUseCase] and [GetReportComparisonUseCase]. */
class GetMonthSpendingUseCase @Inject constructor(
    private val getPeriods: GetPeriodsUseCase,
    private val reportAmounts: ReportAmounts,
    private val compare: GetReportComparisonUseCase
) {
    /** For the month around [now]. Null when there is nothing to tell about it. */
    suspend operator fun invoke(now: Long): Result<MonthSpending?> = resultOf {
        val month = getPeriods().month(now)
        val period = reportAmounts.load(month.start, month.end)
        val spent = period.sum(period.rows.filter { it.transaction.type == TransactionType.EXPENSE })
        val comparison = compare(month.start, month.end, ReportGranularity.MONTH, now).getOrThrow()
        val before = comparison?.expense?.takeIf { it.signum() > 0 }
        if (spent.signum() == 0 && before == null) {
            null
        } else {
            MonthSpending(spent, before, period.unit, period.withoutRate, spentSoFar = comparison?.soFar?.expense ?: spent)
        }
    }
}
