package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.IncomeExpenseSummary
import com.youssefsolh.personalwallet.domain.model.TransactionType
import javax.inject.Inject

/** Income, expense and net for a period, in the default currency. */
class GetIncomeExpenseSummaryUseCase @Inject constructor(
    private val reportAmounts: ReportAmounts
) {
    suspend operator fun invoke(startDate: Long, endDate: Long, period: String): Result<IncomeExpenseSummary> {
        return try {
            val data = reportAmounts.load(startDate, endDate)
            val income = ReportAmounts.sum(data.rows.filter { it.transaction.type == TransactionType.INCOME })
            val expense = ReportAmounts.sum(data.rows.filter { it.transaction.type == TransactionType.EXPENSE })
            Result.success(
                IncomeExpenseSummary(
                    totalIncome = income,
                    totalExpense = expense,
                    netIncome = income - expense,
                    period = period,
                    currencyCode = data.defaultCurrencyCode,
                    currencySymbol = data.defaultCurrencySymbol
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
