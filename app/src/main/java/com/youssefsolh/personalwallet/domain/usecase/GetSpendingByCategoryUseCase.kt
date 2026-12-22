package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

/** Spending per category for a period, in the default currency, largest first. */
class GetSpendingByCategoryUseCase @Inject constructor(
    private val reportAmounts: ReportAmounts,
    private val categoryRepository: CategoryRepository
) {
    suspend operator fun invoke(startDate: Long, endDate: Long): Result<List<CategorySpending>> {
        return try {
            val expenses = reportAmounts.load(startDate, endDate).rows
                .filter { it.transaction.type == TransactionType.EXPENSE }
            val categories = categoryRepository.getAllCategories().first().associateBy { it.id }
            val total = ReportAmounts.sum(expenses)

            val spending = expenses.groupBy { it.transaction.categoryId }
                .map { (categoryId, rows) ->
                    val amount = ReportAmounts.sum(rows)
                    CategorySpending(
                        categoryId = categoryId,
                        categoryName = categories[categoryId]?.name ?: "Unknown",
                        totalAmount = amount,
                        transactionCount = rows.size,
                        percentage = if (total.signum() > 0) {
                            amount.multiply(BigDecimal(100)).divide(total, 2, RoundingMode.HALF_UP).toFloat()
                        } else {
                            0f
                        }
                    )
                }
                .sortedByDescending { it.totalAmount }
            Result.success(spending)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
