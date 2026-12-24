package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject

/**
 * Everything the reports screen shows for a period, from one read of the transactions:
 * the totals, spending per category, and income and spending over time.
 */
class GetReportUseCase @Inject constructor(
    private val reportAmounts: ReportAmounts,
    private val categoryRepository: CategoryRepository
) {
    /** [startDate] and [endDate] are the first and last millisecond of the period. */
    suspend operator fun invoke(
        startDate: Long,
        endDate: Long,
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek
    ): Result<Report> {
        return try {
            val period = reportAmounts.load(startDate, endDate)
            val categories = categoryRepository.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
            val income = period.rows.filter { it.transaction.type == TransactionType.INCOME }
            val expenses = period.rows.filter { it.transaction.type == TransactionType.EXPENSE }
            val totalExpense = ReportAmounts.sum(expenses)

            val spending = expenses.groupBy { it.transaction.categoryId }
                .map { (categoryId, rows) ->
                    val amount = ReportAmounts.sum(rows)
                    CategorySpending(
                        categoryId = categoryId,
                        category = categories[categoryId],
                        totalAmount = amount,
                        transactionCount = rows.size,
                        share = if (totalExpense.signum() > 0) {
                            amount.divide(totalExpense, 4, RoundingMode.HALF_UP).toDouble()
                        } else {
                            0.0
                        }
                    )
                }
                // The id settles ties, so equal amounts keep one order from load to load
                .sortedWith(compareByDescending<CategorySpending> { it.totalAmount }.thenBy { it.categoryId })

            val granularity = ReportBuckets.granularityFor(startDate, endDate, zone, firstDayOfWeek)
            val buckets = ReportBuckets.split(startDate, endDate, granularity, zone, firstDayOfWeek).map { range ->
                ReportBucket(
                    start = range.start,
                    end = range.end,
                    income = ReportAmounts.sum(income.filter { it.transaction.timestamp in range.start..range.end }),
                    expense = ReportAmounts.sum(expenses.filter { it.transaction.timestamp in range.start..range.end })
                )
            }

            Result.success(
                Report(
                    startDate = startDate,
                    endDate = endDate,
                    currencyCode = period.defaultCurrencyCode,
                    currencySymbol = period.defaultCurrencySymbol,
                    totalIncome = ReportAmounts.sum(income),
                    totalExpense = totalExpense,
                    categories = spending,
                    buckets = buckets,
                    granularity = granularity,
                    hasConvertedAmounts = period.hasConvertedAmounts,
                    transactionCount = period.rows.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
