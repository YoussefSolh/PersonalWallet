package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import android.icu.text.ListFormatter
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Formatting for the screens, the widget and the notifications. Everything follows the device's locale.
 *
 * Every amount goes through formatMoney and the functions next to it, so that all of them are hidden
 * at once when the user wants that, and no screen has to think of it.
 */

private fun formatLocale(): Locale = Locale.getDefault(Locale.Category.FORMAT)

/** What every amount looks like while they are hidden. Screen readers say a word instead, see SpokenAmounts. */
const val HIDDEN_AMOUNT = "•••"

/**
 * Whether the user has hidden all amounts. One value for the whole app, which MainActivity keeps as
 * it is in the settings (HiddenAmountsStore): whatever has written an amount is drawn again when it changes.
 */
var areAmountsHidden: Boolean by mutableStateOf(false)

/** What [write] makes of an amount, or [HIDDEN_AMOUNT]. */
inline fun unlessHidden(hidden: Boolean = areAmountsHidden, write: () -> String): String = if (hidden) HIDDEN_AMOUNT else write()

/** Where no screen is, [hidden] has to be read from the settings: nobody may have opened the app yet. */
fun formatMoney(
    amount: BigDecimal,
    unit: MoneyUnit,
    locale: Locale = formatLocale(),
    hidden: Boolean = areAmountsHidden
): String = unlessHidden(hidden) { MoneyFormatter.format(amount, unit, locale) }

/** With "+" for money coming in and "-" for money going out. */
fun formatSignedMoney(amount: BigDecimal, unit: MoneyUnit, incoming: Boolean): String =
    unlessHidden { MoneyFormatter.formatSigned(amount, unit, incoming) }

/**
 * An amount that is never hidden: an example, what comes of a number that is being typed right now,
 * or one in a message that somebody else has to read.
 */
fun formatOpenly(amount: BigDecimal, unit: MoneyUnit): String = MoneyFormatter.format(amount, unit)

/** Nobody reads more names than that in one sentence, and all it says has to fit on a screen or into the widget. */
private const val MOST_NAMES = 20

/**
 * Several names the way the language of the texts writes a list, such as "Cash, Trip, and Bank".
 * Of very many only the first ones.
 */
fun formatList(names: List<String>, locale: Locale = formatLocale()): String {
    val shown = if (names.size > MOST_NAMES) names.take(MOST_NAMES) + "…" else names
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ListFormatter.getInstance(AppLanguage.ofTexts(locale)).format(shown)
    } else {
        shown.joinToString(", ")
    }
}

/**
 * A name that keeps its own direction and does not change that of what is beside it. Two Latin names in
 * an Arabic line, for example, would otherwise be read from the left, against the arrow between them.
 */
fun ownDirection(name: String): String = "\u2068$name\u2069"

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

/** A plain number with the locale's digits and grouping, without trailing zeros: "2.5", "1,000". */
fun formatNumber(value: BigDecimal, locale: Locale = formatLocale()): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 4 }.format(value)

/**
 * What one unit of the currency [base] is in the currency [code], such as "1 USD = 0.92 EUR".
 * Six significant digits are plenty to read, and unlike a fixed number of decimals they also
 * work for very small rates.
 */
fun formatRate(base: String, rate: BigDecimal, code: String, locale: Locale = formatLocale()): String {
    val wholeDigits = rate.precision() - rate.scale()
    val rounded = rate.round(MathContext(maxOf(6, wholeDigits), RoundingMode.HALF_UP)).stripTrailingZeros().toPlainString()
    val style = MoneyStyle.of(locale)
    return if (style.rightToLeft) {
        // Every number and every code needs its own direction, just as in an amount
        "${style.compose("1", sign = null, base)} = ${style.compose(rounded, sign = null, code)}"
    } else {
        // No line ends between a number and its code
        "${style.show("1").text}\u00A0$base = ${style.show(rounded).text}\u00A0$code"
    }
}

/**
 * A stretch of days the way the device's language writes it, such as "Mar 9 – 15, 2026".
 * A whole calendar month or year is named instead: "March 2026", "2026".
 *
 * [start] and [end] are the first and the last millisecond of the stretch.
 */
fun formatPeriod(context: Context, start: Long, end: Long, withYear: Boolean = true): String {
    val stretch = ReportBuckets.Range(start, end)
    val year = if (withYear) DateUtils.FORMAT_SHOW_YEAR else DateUtils.FORMAT_NO_YEAR
    return when (stretch) {
        ReportBuckets.unitContaining(start, ReportGranularity.YEAR) -> formatYear(start)
        ReportBuckets.unitContaining(start, ReportGranularity.MONTH) ->
            DateUtils.formatDateRange(context, start, end, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or year)
        ReportBuckets.unitContaining(start, ReportGranularity.DAY) ->
            DateUtils.formatDateRange(
                context,
                start,
                end,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or
                    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY or year
            )
        else ->
            DateUtils.formatDateRange(context, start, end, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or year)
    }
}

/**
 * The few characters under one step of a chart's time axis: "Sun" or "15" for a day,
 * "Mar 9" for the week that starts then, "Mar" for a month, "2026" for a year.
 */
fun formatAxisDate(
    context: Context,
    start: Long,
    granularity: ReportGranularity,
    stepCount: Int,
    locale: Locale = formatLocale()
): String = when (granularity) {
    // The names of the weekdays fit while there is a week of them at most
    ReportGranularity.DAY -> SimpleDateFormat(if (stepCount <= 7) "EEE" else "d", locale).format(Date(start))
    ReportGranularity.WEEK -> DateUtils.formatDateTime(
        context,
        start,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH
    )
    ReportGranularity.MONTH -> SimpleDateFormat("LLL", locale).format(Date(start))
    ReportGranularity.YEAR -> formatYear(start, locale)
}

private fun formatYear(millis: Long, locale: Locale = formatLocale()): String =
    SimpleDateFormat("yyyy", locale).format(Date(millis))
