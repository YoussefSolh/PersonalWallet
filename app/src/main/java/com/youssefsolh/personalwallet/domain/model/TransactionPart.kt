package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

/** One share of a transaction that belongs to several categories: 40.00 for groceries out of a receipt of 55.00. */
@Serializable
data class TransactionPart(
    val categoryId: String,
    /** In the currency of the transaction. */
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** What the user wrote about this share. Usually nothing. */
    val description: String = ""
)

/**
 * What a transaction counts for in which category. One that is not split counts for its own with all of its amount.
 * Whoever adds up by category has to go through this, and whoever adds up wallets must not: money moves only once.
 */
val Transaction.shares: List<TransactionPart>
    get() = parts.ifEmpty { listOf(TransactionPart(categoryId, amount)) }

val Transaction.isSplit: Boolean get() = parts.isNotEmpty()

/**
 * Whether the parts can be stored: at least two, none of them empty, which make up the whole amount. The transaction
 * itself stands under the category of the first one, for everything that can show only one.
 */
val Transaction.hasSoundParts: Boolean
    get() = parts.isEmpty() || type != TransactionType.TRANSFER && parts.size >= 2 && parts.all { it.amount.signum() > 0 } &&
        parts.first().categoryId == categoryId && parts.fold(BigDecimal.ZERO) { sum, part -> sum + part.amount }.compareTo(amount) == 0

/** What was written about the whole with what was written about one part of it, where there is one place for both. */
fun withNote(description: String, note: String): String = when {
    note.isEmpty() || note == description -> description
    description.isEmpty() -> note
    else -> "$description – $note"
}

/** So many a receipt can be split into by hand. A backup may bring a few more. */
const val MAX_PARTS = 20

/**
 * What the parts are worth after [convert], together exactly what it makes of the whole amount. If each was rounded by
 * itself, a cent could be missing in a report. Null when there is no rate.
 */
inline fun List<TransactionPart>.converted(convert: (BigDecimal) -> BigDecimal?): List<BigDecimal>? {
    var sum = BigDecimal.ZERO
    var worth = BigDecimal.ZERO
    return map { part ->
        sum += part.amount
        val worthSoFar = convert(sum) ?: return null
        (worthSoFar - worth).also { worth = worthSoFar }
    }
}

/**
 * What counts of an [amount] with these parts in a list that was narrowed to [categoryIds]: only the parts in one of them,
 * or everything when it is not split or the list is about all categories. Null when there is no rate.
 */
inline fun List<TransactionPart>.countedIn(
    categoryIds: Set<String>,
    amount: BigDecimal,
    convert: (BigDecimal) -> BigDecimal?
): BigDecimal? {
    if (isEmpty() || categoryIds.isEmpty() || all { it.categoryId in categoryIds }) return convert(amount)
    val worth = converted(convert) ?: return null
    return worth.filterIndexed { index, _ -> this[index].categoryId in categoryIds }.fold(BigDecimal.ZERO, BigDecimal::add)
}
