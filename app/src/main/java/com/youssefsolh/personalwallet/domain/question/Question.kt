package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType

/** What a question wants to know. */
enum class QuestionKind {
    /** What was spent or received in all. */
    SUM,

    /** How many entries there are. */
    COUNT,

    /** What was spent or received per day, week, month, year or entry. */
    AVERAGE,

    /** The largest single entry. */
    BIGGEST,

    /** What is in a wallet or in all of them, or what is open between the user and a person. Always as of now. */
    BALANCE,

    /** What a budget still allows in its current period. */
    BUDGET_LEFT,

    /** The same sum in two periods. */
    COMPARE
}

/** What an average is counted by. */
enum class AverageStep(val unit: ReportGranularity?) {
    DAY(ReportGranularity.DAY),
    WEEK(ReportGranularity.WEEK),
    MONTH(ReportGranularity.MONTH),
    YEAR(ReportGranularity.YEAR),
    ENTRY(null)
}

/** Periods that people have a word for. Which days they are depends on the day of the question. */
enum class NamedPeriod(val unit: ReportGranularity, val back: Int) {
    TODAY(ReportGranularity.DAY, 0),
    YESTERDAY(ReportGranularity.DAY, 1),
    THIS_WEEK(ReportGranularity.WEEK, 0),
    LAST_WEEK(ReportGranularity.WEEK, 1),
    WEEK_BEFORE_LAST(ReportGranularity.WEEK, 2),
    THIS_MONTH(ReportGranularity.MONTH, 0),
    LAST_MONTH(ReportGranularity.MONTH, 1),
    MONTH_BEFORE_LAST(ReportGranularity.MONTH, 2),
    THIS_YEAR(ReportGranularity.YEAR, 0),
    LAST_YEAR(ReportGranularity.YEAR, 1),
    YEAR_BEFORE_LAST(ReportGranularity.YEAR, 2)
}

/** Whole calendar days, counted as [com.youssefsolh.personalwallet.domain.util.LocalDays] counts, the last one included. */
data class QuestionPeriod(
    val first: Long,
    val last: Long,
    /** Set when it is a calendar day, week, month or year, which has one before it. */
    val unit: ReportGranularity? = null
)

/**
 * A question in the one form that the app can answer. It is shown to the user in words of its own, so that they see
 * what the answer is about, and every part can be changed.
 */
data class Question(
    val kind: QuestionKind,
    /** Null for a balance and for a budget, and where income and expenses are looked at together. */
    val type: TransactionType? = TransactionType.EXPENSE,
    /** With the categories below it. Without one a budget is that for all spending. */
    val categoryId: String? = null,
    val walletId: String? = null,
    val debitCardId: String? = null,
    /** Only for a balance: the name of the person. */
    val person: String? = null,
    val tag: String? = null,
    /** Words that have to be in the description. */
    val text: String? = null,
    /** Null for all time. */
    val period: QuestionPeriod? = null,
    /** For [QuestionKind.COMPARE], the earlier one of the two. */
    val comparedWith: QuestionPeriod? = null,
    /** For [QuestionKind.AVERAGE]. */
    val per: AverageStep? = null
)
