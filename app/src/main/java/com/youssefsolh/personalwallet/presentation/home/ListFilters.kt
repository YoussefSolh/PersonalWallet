package com.youssefsolh.personalwallet.presentation.home

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.forSearch

/** The stretches of time a list can be narrowed to. */
enum class TransactionPeriod {
    ALL,
    THIS_MONTH,
    LAST_MONTH,
    LAST_30_DAYS,
    THIS_YEAR,

    /** Days the user has picked, see [ListFilters.days]. */
    CUSTOM;

    /** Its first and last moment, with months as the user counts them. Null for all time and for picked days. */
    fun range(periods: Periods, now: Long): ReportBuckets.Range? = when (this) {
        ALL, CUSTOM -> null
        THIS_MONTH -> periods.month(now)
        LAST_MONTH -> periods.month(periods.month(now).start - 1)
        LAST_30_DAYS -> {
            val today = LocalDays.number(now)
            ReportBuckets.Range(LocalDays.start(today - 29), LocalDays.end(today))
        }
        THIS_YEAR -> periods.containing(now, ReportGranularity.YEAR)
    }
}

/** What the user has narrowed a list to, besides the text to search for. */
data class ListFilters(
    val type: TransactionType? = null,
    val period: TransactionPeriod = TransactionPeriod.ALL,
    /** For [TransactionPeriod.CUSTOM]: from the first moment of the first day to the last of the last. */
    val days: ReportBuckets.Range? = null,
    val walletId: String? = null,
    /** With the categories below it, unless [withoutSubcategories]. */
    val categoryId: String? = null,
    val withoutSubcategories: Boolean = false,
    val tag: String? = null,
    /** What was paid with this debit card. */
    val debitCardId: String? = null,
    /** Words that have to be in the description. Unlike the search they don't find the names of categories. */
    val words: String? = null,
    /** Set when the list explains a number in a report: it then shows just what the report counts. */
    val onlyInReports: Boolean = false,
    /** Only what the user has not found at the bank yet. */
    val onlyUnchecked: Boolean = false
) {
    /** How many of them the user sees and can take away. */
    val count: Int
        get() = listOf(type != null, period != TransactionPeriod.ALL, walletId != null, categoryId != null, tag != null, debitCardId != null, words != null, onlyUnchecked)
            .count { it }

    /** Only what is in this wallet, or in any. A debit card pays from one wallet, so another one takes it away. */
    fun withWallet(id: String?, cards: List<DebitCard>): ListFilters {
        val fits = id == null || cards.find { it.id == debitCardId }?.walletId == id
        return copy(walletId = id, debitCardId = debitCardId.takeIf { fits })
    }

    fun toFilter(
        text: String,
        categories: List<Category>,
        /** What the user reads for a category. A search finds that too. */
        nameOf: (Category) -> String,
        /** And for the fee of a transfer. */
        feeName: String,
        periods: Periods,
        now: Long,
        /** Every way the [tag] is written. */
        tagSpellings: Set<String> = emptySet()
    ): TransactionFilter {
        val range = if (period == TransactionPeriod.CUSTOM) days else period.range(periods, now)
        val wanted = text.forSearch()
        return TransactionFilter(
            text = text.ifEmpty { words.orEmpty() },
            textCategoryIds = if (wanted.isEmpty()) {
                emptySet()
            } else {
                categories.filter { nameOf(it).forSearch().contains(wanted) }.map { it.id }.toSet()
            },
            textNamesFees = text.isNotEmpty() && feeName.contains(text, ignoreCase = true),
            type = type,
            walletId = walletId,
            categoryIds = when {
                categoryId == null -> emptySet()
                withoutSubcategories -> setOf(categoryId)
                else -> CategoryTree(categories).withChildren(categoryId)
            },
            // Also itself, or a tag that is gone would find everything
            tagSpellings = if (tag == null) emptySet() else tagSpellings + tag,
            debitCardId = debitCardId,
            start = range?.start,
            end = range?.end,
            onlyInReports = onlyInReports,
            isChecked = false.takeIf { onlyUnchecked }
        )
    }

    /** For when Android closes the app in the background, see keepForm. */
    fun toForm(): Map<String, String?> = mapOf(
        "type" to type?.name,
        "period" to period.name,
        "start" to days?.start?.toString(),
        "end" to days?.end?.toString(),
        "wallet" to walletId,
        "category" to categoryId,
        "categoryOnly" to withoutSubcategories.toString(),
        "tag" to tag,
        "debitCard" to debitCardId,
        "words" to words,
        "inReports" to onlyInReports.toString(),
        "unchecked" to onlyUnchecked.toString()
    )

    companion object {
        fun fromForm(form: Map<String, String?>): ListFilters {
            val start = form["start"]?.toLongOrNull()
            val end = form["end"]?.toLongOrNull()
            return ListFilters(
                type = form["type"]?.let { TransactionType.valueOf(it) },
                period = form["period"]?.let { TransactionPeriod.valueOf(it) } ?: TransactionPeriod.ALL,
                days = if (start != null && end != null) ReportBuckets.Range(start, end) else null,
                walletId = form["wallet"],
                categoryId = form["category"],
                withoutSubcategories = form["categoryOnly"].toBoolean(),
                tag = form["tag"],
                debitCardId = form["debitCard"],
                words = form["words"],
                onlyInReports = form["inReports"].toBoolean(),
                onlyUnchecked = form["unchecked"].toBoolean()
            )
        }
    }
}
