package com.youssefsolh.personalwallet.domain.model

/** Which transactions a list shows. What is null, empty or false does not narrow it. */
data class TransactionFilter(
    /** Part of what the user wrote about it or about one of its parts, or of a tag. Capital letters and accents make no difference, see forSearch. */
    val text: String = "",
    /** Categories whose names contain [text] too: a list shows the name where nothing was written. */
    val textCategoryIds: Set<String> = emptySet(),
    /** Whether [text] is also a part of what a list calls the fee of a transfer. */
    val textNamesFees: Boolean = false,
    val type: TransactionType? = null,
    /** Everything that changed the balance of this wallet, transfers in both directions included. */
    val walletId: String? = null,
    /** Any of these, also when only a part of a transaction belongs to one. A main category comes with what is below it, see CategoryTree.withChildren. */
    val categoryIds: Set<String> = emptySet(),
    /** Every way one tag is written, see UsedTag. */
    val tagSpellings: Set<String> = emptySet(),
    /** Paid with this debit card. */
    val debitCardId: String? = null,
    /** The first and the last moment. */
    val start: Long? = null,
    val end: Long? = null,
    /** Only what a report counts: no balance adjustments and no debts with people. */
    val onlyInReports: Boolean = false,
    /** Whether it was found at the bank, see [Transaction.isChecked]. */
    val isChecked: Boolean? = null,
    /** What is not ticked, and what was ticked or changed since this moment. */
    val uncheckedSince: Long? = null,
    /** Set to find not what there is, but what was deleted at this moment or later. */
    val deletedSince: Long? = null
)
