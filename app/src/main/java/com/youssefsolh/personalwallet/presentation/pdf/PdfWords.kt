package com.youssefsolh.personalwallet.presentation.pdf

import android.content.Context
import android.view.View
import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.pdf.PdfShare
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.tidyName
import com.youssefsolh.personalwallet.domain.util.withMarksForIsolates
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartScale
import com.youssefsolh.personalwallet.presentation.ui.chart.labelRes
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.presentation.ui.common.formatAxisDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatNumber
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import java.math.BigDecimal

/**
 * The texts of a report, in the language of [context]. Somebody else may read it, so amounts are
 * there also while the user hides them on the phone.
 *
 * All texts go through [readable]: a program that shows a PDF, or searches in it, knows the old marks
 * for directions better than the ones the screens use.
 */
class PdfWords(private val context: Context) {

    val isRightToLeft: Boolean = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    private val countsInTenThousands = context.resources.getBoolean(R.bool.chart_counts_in_ten_thousands)
    private val countsInLakhs = context.resources.getBoolean(R.bool.chart_counts_in_lakhs)

    fun text(@StringRes id: Int, vararg args: String): String = readable(context.getString(id, *args))

    fun amount(amount: BigDecimal, unit: MoneyUnit): String = readable(formatOpenly(amount, unit))

    fun percent(fraction: Double): String = readable(formatPercent(fraction))

    fun day(time: Long): String = readable(formatDate(time))

    fun period(range: ReportBuckets.Range, withYear: Boolean = true): String =
        readable(formatPeriod(context, range.start, range.end, withYear))

    /** What the user wrote, in one line and in its own direction. */
    fun own(written: String): String = readable(ownDirection(tidyName(written.cutTo(MOST_TO_READ)).cutTo(MOST_TO_READ)))

    fun category(spending: CategorySpending): String {
        val builtIn = builtInCategoryNameRes(spending.categoryId)
        val name = spending.category?.name
        return when {
            builtIn != null -> text(builtIn)
            name.isNullOrBlank() -> text(R.string.category_unknown)
            else -> own(name)
        }
    }

    /** The category of a transaction or of a part of it, with what the user wrote about that part. */
    fun share(share: PdfShare): String {
        val name = own(share.category.ifBlank { context.getString(R.string.category_unknown) })
        return if (share.description.isBlank()) name else name + " · " + own(share.description)
    }

    fun shareWithAmount(share: PdfShare, unit: MoneyUnit): String =
        text(R.string.people_label_and_amount, share(share), formatOpenly(share.amount ?: BigDecimal.ZERO, unit))

    /** "12% more", or null when there was nothing before to measure against. */
    fun change(current: BigDecimal, before: BigDecimal): String? {
        if (before.signum() <= 0) return null
        val change = (current - before).toDouble() / before.toDouble()
        val size = formatPercent(kotlin.math.abs(change))
        return when {
            kotlin.math.abs(change) < 0.0005 -> text(R.string.reports_change_same)
            change > 0 -> text(R.string.reports_change_more, size)
            else -> text(R.string.reports_change_less, size)
        }
    }

    // Along the axes of the chart

    fun step(start: Long, granularity: ReportGranularity, count: Int): String = readable(formatAxisDate(context, start, granularity, count))

    fun axis(ticks: List<BigDecimal>): List<String> {
        val magnitude = ChartScale.magnitudeFor(ticks.last(), countsInTenThousands, countsInLakhs)
        return ticks.map { tick ->
            val label = magnitude.labelRes().takeIf { tick.signum() != 0 }
            val number = formatNumber(ChartScale.inMagnitude(tick, magnitude))
            readable(if (label == null) number else context.getString(label, number))
        }
    }

    private fun readable(text: String): String = text.withMarksForIsolates(isRightToLeft)

    private companion object {
        /** More than the lines of any cell can show, and far less than somebody can write about a transaction. */
        const val MOST_TO_READ = 400
    }
}
