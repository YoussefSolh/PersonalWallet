package com.youssefsolh.personalwallet.domain.model

/** A tag that transactions have. There are no others: one that nobody uses any more is gone. */
data class UsedTag(
    val name: String,
    /** How many transactions have it. */
    val uses: Int,
    /** The date of the latest of them. */
    val lastUse: Long = 0L,
    /** Every way it is written. More than one only in data from elsewhere. */
    val spellings: Set<String> = setOf(name)
)

/** The tags of a transaction before and after a change to a tag. */
data class TagChange(val transactionId: String, val before: List<String>, val after: List<String>)
