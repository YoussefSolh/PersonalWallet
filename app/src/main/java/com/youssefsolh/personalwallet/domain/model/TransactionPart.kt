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
