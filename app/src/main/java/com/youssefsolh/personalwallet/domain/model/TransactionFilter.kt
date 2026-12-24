package com.youssefsolh.personalwallet.domain.model

/** Which transactions a list shows. What is null, empty or false does not narrow it. */
data class TransactionFilter(
    /** Part of what the user wrote. Capital letters and accents make no difference, see forSearch. */
    val text: String = "",
    /** Categories whose names contain [text] too: a list shows the name where nothing was written. */
    val textCategoryIds: Set<String> = emptySet(),
    val type: TransactionType? = null,
    /** Everything that changed the balance of this wallet, transfers in both directions included. */
    val walletId: String? = null,
    /** Any of these. A main category comes with what is below it, see CategoryTree.withChildren. */
    val categoryIds: Set<String> = emptySet(),
    /** The first and the last moment. */
    val start: Long? = null,
    val end: Long? = null,
    /** Only what a report counts: no balance adjustments and no debts with people. */
    val onlyInReports: Boolean = false
)
