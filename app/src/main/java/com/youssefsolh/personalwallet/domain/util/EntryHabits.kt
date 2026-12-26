package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import kotlin.math.pow

/**
 * What someone usually writes down, worked out from their latest [entries]: the wallet they used
 * last, the categories they use, and the entries that come back.
 *
 * An entry of today counts for one, and for half as much with every [HALF_LIFE_DAYS] days that
 * pass. So what is done every day soon outweighs what used to be done, and nothing has a date on
 * which it is suddenly forgotten.
 */
class EntryHabits(private val entries: List<PastEntry>, private val now: Long) {

    /** The wallet of the entry that was written down last, whatever its date is. */
    val lastWalletId: String? = entries.maxByOrNull { it.createdAt }?.walletId

    /** The entry that was written down last in one of these wallets. */
    fun lastIn(walletIds: Set<String>): PastEntry? = entries.filter { it.walletId in walletIds }.maxByOrNull { it.createdAt }

    /** How much each category is used these days, by its id. Those that are not used are missing. */
    val categoryUse: Map<String, Double> = entries.flatMap { entry -> entry.categoryIds.map { it to entry } }.groupingBy { it.first }
        .fold(0.0) { sum, (_, entry) -> sum + weightOf(entry.timestamp) }

    /**
     * The [count] categories out of [categories] to have at hand: the most used ones, and as long
     * as there are not enough of those, the ones most people need.
     */
    fun favourites(categories: List<Category>, count: Int = FAVOURITES): List<Category> {
        val places = DefaultCategories.common.withIndex().associate { (place, id) -> id to place }
        return categories
            .sortedWith(
                compareByDescending<Category> { categoryUse[it.id] ?: 0.0 }
                    .thenBy { places[it.id] ?: Int.MAX_VALUE }
            )
            .take(count)
    }

    /**
     * The entries to offer before anything is typed, the most likely one first. With a [walletId]
     * only entries of that wallet.
     *
     * Entries with the same description are one suggestion, with the amount that is usual for it.
     * One without a description is only worth offering when the same amount came back: the category
     * alone is a button already. One of several categories has none to call it by.
     */
    fun suggestions(type: TransactionType, walletId: String? = null, count: Int = SUGGESTIONS): List<PastEntry> = entries
        .filter { it.type == type && (walletId == null || it.walletId == walletId) }
        .groupBy { entry -> entry.description.forSearch().ifEmpty { "${entry.categoryId} ${entry.amount.toKey()}" } }
        .values
        .filter { alike -> alike.first().description.isNotBlank() || alike.size > 1 && alike.none { it.categoryIds.size > 1 } }
        .sortedWith(
            compareByDescending<List<PastEntry>> { alike -> alike.sumOf { weightOf(it.timestamp) } }
                .thenByDescending { alike -> alike.maxOf { it.timestamp } }
        )
        .take(count)
        .map(::usualOne)

    /** Of entries with the same description: the latest one with the amount that counts for most. */
    private fun usualOne(alike: List<PastEntry>): PastEntry = alike
        .groupBy { it.amount.toKey() }
        .values
        .maxWith(
            compareBy<List<PastEntry>> { same -> same.sumOf { weightOf(it.timestamp) } }
                .thenBy { same -> same.maxOf { it.timestamp } }
        )
        .maxBy { it.timestamp }

    private fun weightOf(timestamp: Long): Double =
        0.5.pow((now - timestamp).coerceAtLeast(0) / (HALF_LIFE_DAYS * DAY_MILLIS))

    /** 3.5 and 3.50 are the same amount. */
    private fun BigDecimal.toKey(): String = stripTrailingZeros().toPlainString()

    companion object {
        const val FAVOURITES = 6
        const val SUGGESTIONS = 4

        private const val HALF_LIFE_DAYS = 30.0
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000

        /** For someone who has not written anything down yet. */
        val NONE = EntryHabits(emptyList(), now = 0)
    }
}
