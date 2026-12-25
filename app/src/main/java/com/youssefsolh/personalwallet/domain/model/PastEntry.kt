package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/** What is remembered of an earlier income or expense, so that it can be suggested again. */
data class PastEntry(
    val type: TransactionType,
    val description: String,
    val categoryId: String,
    val walletId: String,
    val amount: BigDecimal,
    val timestamp: Long,
    /** When it was written down, which can be on another day than [timestamp]. */
    val createdAt: Long,
    /** How many entries it stands for: those with the same description. */
    val uses: Int = 1,
    /** All categories it was for. */
    val categoryIds: Set<String> = setOf(categoryId),
    val debitCardId: String? = null
)
