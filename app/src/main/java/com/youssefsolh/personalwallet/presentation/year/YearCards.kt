package com.youssefsolh.personalwallet.presentation.year

import android.content.Context
import android.view.View
import androidx.annotation.DrawableRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.usecase.YearCategory
import com.youssefsolh.personalwallet.domain.usecase.YearReview
import com.youssefsolh.personalwallet.domain.util.withMarksForIsolates
import com.youssefsolh.personalwallet.presentation.people.StatementLine
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import java.math.BigDecimal
import kotlin.math.abs

/** One fact on a card. The screen and the picture are made of the same ones, so they say the same. */
data class YearFact(val text: String, val amount: String? = null, val note: String? = null)

data class YearCard(val title: String, val facts: List<YearFact>, @param:DrawableRes val icon: Int)

/** Puts a [YearReview] into words, with amounts or without any. */
class YearWords(private val context: Context, private val withAmounts: Boolean, private val money: (BigDecimal, MoneyUnit) -> String = ::formatOpenly) {

    val isRightToLeft: Boolean = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    fun titleOf(review: YearReview): String = text(R.string.year_title, yearOf(review))

    /** Said in December, when some days are still to come. */
    fun untilOf(review: YearReview, now: Long): String? = if (review.isOver) null else text(R.string.year_until, formatDate(now))

    fun cardsOf(review: YearReview): List<YearCard> = buildList {
        val unit = review.unit
        if (withAmounts) {
            add(
                YearCard(
                    text(R.string.reports_trend_title),
                    listOf(
                        YearFact(text(R.string.reports_income), money(review.income, unit)),
                        YearFact(text(R.string.reports_expenses), money(review.expense, unit)),
                        YearFact(text(R.string.reports_net), money(review.net, unit))
                    ),
                    R.drawable.symbol_bar_chart
                )
            )
        }
        review.topMonth?.let { month ->
            add(YearCard(text(R.string.year_top_month), listOf(YearFact(formatPeriod(context, month.start, month.end, withYear = false), amount(month.expense, unit))), R.drawable.symbol_calendar_today))
        }
        if (review.categories.isNotEmpty()) {
            add(YearCard(text(R.string.year_categories), review.categories.map { YearFact(nameOf(it.categoryId, it.category), amount(it.amount, unit), changeOf(it)) }, R.drawable.symbol_pie_chart))
        }
        review.biggest?.let { entry ->
            val transaction = entry.transaction
            val name = transaction.userDescription.ifEmpty { nameOf(transaction.categoryId, null) }
            add(YearCard(text(R.string.year_biggest), listOf(YearFact(ownDirection(name), amount(entry.amount, entry.unit), formatDate(transaction.timestamp))), R.drawable.symbol_receipt_long))
        }
        review.putAside?.takeIf { withAmounts }?.let { add(YearCard(text(R.string.year_saved), listOf(YearFact(text(R.string.year_put_aside), money(it, unit))), R.drawable.symbol_savings)) }
        review.subscriptions?.let { subscriptions ->
            val about = if (withAmounts) text(R.string.ask_about, money(subscriptions.amount, unit)) else null
            val count = context.resources.getQuantityString(R.plurals.year_subscriptions_count, subscriptions.count, subscriptions.count)
            add(YearCard(text(R.string.year_subscriptions), listOf(YearFact(count, about)), R.drawable.symbol_autorenew))
        }
        review.quietDays?.let { days ->
            add(YearCard(text(R.string.year_quiet_days), listOf(YearFact(text(R.string.year_days_of, formatCount(days), formatCount(review.countedDays)))), R.drawable.symbol_self_improvement))
        }
    }

    /** The same as lines for the picture. */
    fun linesOf(review: YearReview, now: Long): List<StatementLine> = buildList {
        add(StatementLine(StatementLine.Kind.NAME, titleOf(review)))
        untilOf(review, now)?.let { add(StatementLine(StatementLine.Kind.DATE, it)) }
        cardsOf(review).forEach { card ->
            add(StatementLine(StatementLine.Kind.HEADING, card.title))
            card.facts.forEach { fact ->
                add(StatementLine(StatementLine.Kind.DEBT, fact.text, fact.amount))
                fact.note?.let { add(StatementLine(StatementLine.Kind.DETAIL, it)) }
            }
        }
    }.map { StatementLine(it.kind, it.text.withMarksForIsolates(isRightToLeft), it.amount?.withMarksForIsolates(isRightToLeft)) }

    private fun yearOf(review: YearReview) = formatPeriod(context, review.start, review.end)

    private fun amount(amount: BigDecimal, unit: MoneyUnit): String? = if (withAmounts) money(amount, unit) else null

    private fun changeOf(category: YearCategory): String? {
        val change = category.change ?: return null
        val percent = formatPercent(abs(change))
        return when {
            abs(change) < SMALLEST_CHANGE -> text(R.string.year_change_same)
            change > 0 -> text(R.string.year_change_more, percent)
            else -> text(R.string.year_change_less, percent)
        }
    }

    private fun nameOf(categoryId: String, category: Category?): String =
        builtInCategoryNameRes(categoryId)?.let { context.getString(it) } ?: category?.name?.takeIf { it.isNotBlank() }?.let(::ownDirection) ?: context.getString(R.string.category_unknown)

    private fun text(id: Int, vararg arguments: Any): String = context.getString(id, *arguments)

    private companion object {
        /** Less than that is shown as nothing. */
        const val SMALLEST_CHANGE = 0.0005
    }
}
