package com.youssefsolh.personalwallet.domain.model

/** Which transactions a list shows. What is null, empty or false does not narrow it. */
data class TransactionFilter(
    /** Part of what the user wrote. Capital letters make no difference. */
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
) {
    /** The rule that the database's query follows as well. */
    fun matches(transaction: Transaction): Boolean =
        matchesText(transaction.description, transaction.categoryId) &&
            (type == null || transaction.type == type) &&
            (walletId == null || transaction.fromWalletId == walletId || transaction.toWalletId == walletId) &&
            (categoryIds.isEmpty() || transaction.categoryId in categoryIds) &&
            (start == null || transaction.timestamp >= start) &&
            (end == null || transaction.timestamp <= end) &&
            (!onlyInReports || transaction.categoryId !in SystemCategories.notInReports)

    fun matchesText(description: String, categoryId: String): Boolean =
        text.isEmpty() || categoryId in textCategoryIds || description.contains(text, ignoreCase = true)
}
