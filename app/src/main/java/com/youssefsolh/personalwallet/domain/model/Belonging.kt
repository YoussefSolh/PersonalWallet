package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal
import kotlinx.serialization.Serializable

enum class BelongingKind { GOLD, CAR, PROPERTY, INVESTMENT, OTHER }

/** Something the user owns that is no money in a wallet. What it is worth is only ever what they say. */
@Serializable
data class Belonging(
    val id: String,
    val name: String,
    val kind: BelongingKind,
    /** All of its values are in this currency. */
    val currency: String,
    val note: String = "",
    val quantity: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** What [quantity] counts, in the user's own words: grams, shares. */
    val unit: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

/** What all of a [Belonging] was worth on a day. There is one for each day at most. */
@Serializable
data class BelongingValue(
    val id: String,
    val belongingId: String,
    /** A number as in LocalDays. */
    val day: Long,
    /** Zero from the day on which it was sold or given away. */
    val value: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val createdAt: Long = System.currentTimeMillis()
)

data class BelongingWithValues(
    val belonging: Belonging,
    /** The oldest first. */
    val values: List<BelongingValue> = emptyList()
) {
    /** What the user said last, on [day] or before it. Null when they had not said anything by then. */
    fun valueOn(day: Long): BelongingValue? = values.lastOrNull { it.day <= day }
}
