package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Writes amounts the way people write money in a language and a country, see [MoneyStyle]. The
 * symbol and the decimals are the currency's own, because a wallet can be in any currency.
 *
 * An amount is never rounded for show. One with more decimals than its currency usually has,
 * from the time before the currency was set to fewer, is written with all of them.
 */
object MoneyFormatter {

    fun format(
        amount: BigDecimal,
        unit: MoneyUnit,
        locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    ): String = MoneyStyle.of(locale)
        .compose(plain(amount.abs(), unit.decimals), sign = if (amount.signum() < 0) '-' else null, unit.symbol)

    /** With "+" for money coming in and "-" for money going out. */
    fun formatSigned(
        amount: BigDecimal,
        unit: MoneyUnit,
        incoming: Boolean,
        locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    ): String = MoneyStyle.of(locale)
        .compose(plain(amount.abs(), unit.decimals), sign = if (incoming) '+' else '-', unit.symbol)

    /**
     * The amount as plain text, "1234.50": what an amount field starts with, and what goes into
     * a file for other programs.
     */
    fun plain(amount: BigDecimal, decimals: Int): String =
        amount.setScale(decimalsToShow(amount, decimals), RoundingMode.UNNECESSARY).toPlainString()

    private fun decimalsToShow(amount: BigDecimal, decimals: Int): Int {
        val needed = amount.decimalsNeeded()
        // One decimal alone does not look like money: "1500.50" and not "1500.5"
        return if (needed <= decimals) decimals else maxOf(needed, CurrencyDecimals.DEFAULT)
    }
}

/** How many decimals the number has when the zeros at its end are left out. */
fun BigDecimal.decimalsNeeded(): Int = if (signum() == 0) 0 else stripTrailingZeros().scale().coerceAtLeast(0)
