package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

/**
 * Loads the income and expense rows of a period with each amount converted to the
 * default currency at **current** rates, added up in BigDecimal.
 *
 * Balance adjustments are left out: they correct a balance, they are not income or spending.
 */
class ReportAmounts @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository
) {
    data class Row(val transaction: Transaction, val amountInDefault: BigDecimal)

    data class Period(val rows: List<Row>, val defaultCurrencyCode: String, val defaultCurrencySymbol: String)

    suspend fun load(startDate: Long, endDate: Long): Period {
        val walletCurrency = walletRepository.getAllWallets().first().associate { it.id to it.currency }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val default = currencies.values.firstOrNull { it.isDefault }

        val rows = transactionRepository.getIncomeAndExpensesBetween(startDate, endDate)
            .filter { it.type == TransactionType.INCOME || it.type == TransactionType.EXPENSE }
            .filterNot { it.categoryId == SystemCategories.ADJUSTMENT_INCOME || it.categoryId == SystemCategories.ADJUSTMENT_EXPENSE }
            .map { t ->
                val walletId = if (t.type == TransactionType.INCOME) t.toWalletId else t.fromWalletId
                // A deleted wallet is not in the list; fall back to the currency recorded on the row
                val code = walletId?.let { walletCurrency[it] } ?: t.originalCurrency
                val currency = currencies[code]
                val converted = if (currency == null || default == null || currency.code == default.code) {
                    t.amount
                } else {
                    currency.toDefault(t.amount)
                }
                Row(t, converted)
            }

        return Period(
            rows = rows,
            defaultCurrencyCode = default?.code ?: "USD",
            defaultCurrencySymbol = default?.symbol ?: "$"
        )
    }

    companion object {
        fun sum(rows: List<Row>): BigDecimal =
            rows.fold(BigDecimal.ZERO) { acc, row -> acc + row.amountInDefault }.setScale(2, RoundingMode.HALF_UP)
    }
}
