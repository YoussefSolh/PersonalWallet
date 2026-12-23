package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

/** How much the user wants to spend on one category in a calendar month. */
@Serializable
data class Budget(
    val id: String,
    val categoryId: String,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** The currency the limit was set in. It keeps its value when the default currency changes. */
    val currency: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** A budget next to what was spent, both in the default currency. */
data class BudgetStatus(
    val budget: Budget,
    /** Null when the category no longer exists. */
    val category: Category?,
    val limit: BigDecimal,
    val spent: BigDecimal
) {
    val remaining: BigDecimal get() = limit - spent
    val isOver: Boolean get() = spent > limit

    /** Spending as a part of the limit: 1 is all of it, more than 1 is over. */
    val fraction: Float get() = if (limit.signum() > 0) (spent.toDouble() / limit.toDouble()).toFloat() else 1f
}
