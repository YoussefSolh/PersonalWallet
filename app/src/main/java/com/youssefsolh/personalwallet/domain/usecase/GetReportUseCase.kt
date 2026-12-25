package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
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
    /** [startDate] and [endDate] are the first and last millisecond of the period, [walletIds] is null for all wallets. */
    suspend operator fun invoke(
        startDate: Long,
        endDate: Long,
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek,
        walletIds: Set<String>? = null
    ): Result<Report> {
        return try {
            val period = reportAmounts.load(startDate, endDate, walletIds = walletIds)
            val categories = categoryRepository.getAllCategoriesIncludingDeleted().first()
            val income = period.rows.filter { it.transaction.type == TransactionType.INCOME }
            val expenses = period.rows.filter { it.transaction.type == TransactionType.EXPENSE }
            val totalExpense = period.sum(expenses)

            val granularity = ReportBuckets.granularityFor(startDate, endDate, zone, firstDayOfWeek)
            val buckets = ReportBuckets.split(startDate, endDate, granularity, zone, firstDayOfWeek).map { range ->
                ReportBucket(
                    start = range.start,
                    end = range.end,
                    income = period.sum(income.filter { it.transaction.timestamp in range.start..range.end }),
                    expense = period.sum(expenses.filter { it.transaction.timestamp in range.start..range.end })
                )
            }

            Result.success(
                Report(
                    startDate = startDate,
                    endDate = endDate,
                    currencyCode = period.defaultCurrencyCode,
                    unit = period.unit,
                    totalIncome = period.sum(income),
                    totalExpense = totalExpense,
                    categories = byCategory(period, expenses, categories),
                    incomeCategories = byCategory(period, income, categories),
                    buckets = buckets,
                    granularity = granularity,
                    hasConvertedAmounts = period.hasConvertedAmounts,
                    withoutRate = period.withoutRate,
                    transactionCount = period.count(period.rows)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Every main category with its subcategories added up, and those one by one to open it up. */
    private fun byCategory(
        period: ReportAmounts.Period,
        allRows: List<ReportAmounts.Row>,
        categories: List<Category>
    ): List<CategorySpending> {
        val tree = CategoryTree(categories)
        val byId = categories.associateBy { it.id }
        val total = period.sum(allRows)

        fun spending(categoryId: String, rows: List<ReportAmounts.Row>, parts: List<CategorySpending>): CategorySpending {
            val amount = period.sum(rows)
            return CategorySpending(
                categoryId = categoryId,
                category = byId[categoryId],
                totalAmount = amount,
                transactionCount = period.count(rows),
                share = if (total.signum() > 0) {
                    amount.divide(total, 4, RoundingMode.HALF_UP).toDouble()
                } else {
                    0.0
                },
                parts = parts
            )
        }

        // The id settles ties, so equal amounts keep one order from load to load
        val largestFirst = compareByDescending<CategorySpending> { it.totalAmount }.thenBy { it.categoryId }
        return allRows.groupBy { tree.mainIdOf(it.categoryId) }.map { (mainId, rows) ->
            val rowsOfParts = rows.groupBy { it.categoryId }
            val parts = if (rowsOfParts.keys == setOf(mainId)) {
                emptyList()
            } else {
                rowsOfParts.map { (id, partRows) -> spending(id, partRows, parts = emptyList()) }.sortedWith(largestFirst)
            }
            spending(mainId, rows, parts)
        }.sortedWith(largestFirst)
    }
}
