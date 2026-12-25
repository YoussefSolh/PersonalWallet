package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportEntry
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.converted
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Loads the income and expense rows of a period with each amount converted to the
 * default currency at **current** rates, added up in BigDecimal.
 *
 * Balance adjustments and debts with people are left out: they change a balance, but nothing
 * is earned or spent. So are rows in a currency without an exchange rate, because nobody knows
 * what they are worth; [Period.withoutRate] says which currencies these are.
 */
class ReportAmounts @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository
) {
    /** What an income or an expense counts for in one category. One that is split has several, one right after the other. */
    data class Row(val transaction: ReportEntry, val categoryId: String, val amountInDefault: BigDecimal)

    data class Period(
        val rows: List<Row>,
        val defaultCurrencyCode: String,
        /** How amounts in the default currency are written. */
        val unit: MoneyUnit,
        /** True when some rows were in another currency and had to be converted. */
        val hasConvertedAmounts: Boolean = false,
        /** The codes of the currencies whose rows are missing here. */
        val withoutRate: List<String> = emptyList()
    ) {
        /** What rows of this period add up to. */
        fun sum(rows: List<Row>): BigDecimal =
            rows.fold(BigDecimal.ZERO.setScale(unit.decimals)) { acc, row -> acc + row.amountInDefault }

        /** How many transactions these rows are about. They have to be in the order of the period. */
        fun count(rows: List<Row>): Int = rows.indices.count { it == 0 || rows[it].transaction !== rows[it - 1].transaction }
    }

    /**
     * Of everything, or of [categoryIds] only, or of what [walletIds] earned and spent. Not for the main thread: there can
     * be ten thousands of rows.
     */
    suspend fun load(startDate: Long, endDate: Long, categoryIds: Set<String>? = null, walletIds: Set<String>? = null): Period {
        val walletCurrency = walletRepository.getAllWallets().first().associate { it.id to it.currency }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val default = currencies.values.firstOrNull { it.isDefault }

        var converted = false
        val withoutRate = sortedSetOf<String>()
        val rows = ArrayList<Row>()
        transactionRepository.getIncomeAndExpensesBetween(startDate, endDate, categoryIds)
            .filter { it.type == TransactionType.INCOME || it.type == TransactionType.EXPENSE }
            .filterNot { it.categoryId in SystemCategories.notInReports }
            .filter { walletIds == null || (if (it.type == TransactionType.INCOME) it.toWalletId else it.fromWalletId) in walletIds }
            .forEach { t ->
                val walletId = if (t.type == TransactionType.INCOME) t.toWalletId else t.fromWalletId
                // A deleted wallet is not in the list; fall back to the currency recorded on the row
                val code = walletId?.let { walletCurrency[it] } ?: t.originalCurrency
                // Each transaction to the decimals of the default currency, and its parts to what makes up
                // just that, so that categories, steps and totals add up to each other
                fun convert(amount: BigDecimal): BigDecimal? = default?.let { currencies[code]?.convert(amount, it) }
                val isKnown = if (t.parts.isEmpty()) {
                    convert(t.amount)?.let { rows.add(Row(t, t.categoryId, it)) } != null
                } else {
                    t.parts.converted(::convert)?.forEachIndexed { index, amount ->
                        val categoryId = t.parts[index].categoryId
                        if (categoryIds == null || categoryId in categoryIds) rows.add(Row(t, categoryId, amount))
                    } != null
                }
                if (isKnown) converted = converted || code != default?.code else withoutRate += code
            }

        return Period(
            rows = rows,
            defaultCurrencyCode = default?.code.orEmpty(),
            unit = default?.unit ?: MoneyUnit(symbol = ""),
            hasConvertedAmounts = converted,
            withoutRate = withoutRate.toList()
        )
    }
}
