package com.youssefsolh.personalwallet.presentation.ui.common

import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/** Formatting for the screens. Everything follows the device's locale. */

private fun formatLocale(): Locale = Locale.getDefault(Locale.Category.FORMAT)

fun formatMoney(amount: BigDecimal, symbol: String): String = MoneyFormatter.format(amount, symbol)

/** A date like "Dec 23, 2026" in en-US, or "23.12.2026" in de-DE. */
fun formatDate(millis: Long, locale: Locale = formatLocale()): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))

/** A date with the time of day. */
fun formatDateTime(millis: Long, locale: Locale = formatLocale()): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

/** [fraction] is 0..1; shown with at most one decimal place, e.g. "42.5%". */
fun formatPercent(fraction: Double, locale: Locale = formatLocale()): String =
    NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }.format(fraction)

/** A whole number with the locale's digits and grouping, e.g. "1,250". */
fun formatCount(count: Int, locale: Locale = formatLocale()): String =
    NumberFormat.getIntegerInstance(locale).format(count)
