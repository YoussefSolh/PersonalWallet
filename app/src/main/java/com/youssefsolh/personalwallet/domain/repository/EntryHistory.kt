package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType

/**
 * The income and expenses of earlier, for suggestions. Transfers, debts and corrections of a
 * balance are never among them.
 */
interface EntryHistory {
    /** The latest entries, newest first. */
    suspend fun latest(limit: Int): List<PastEntry>

    /** Every description that was ever used for [type], with the entry it was used for last. */
    suspend fun descriptions(type: TransactionType): List<PastEntry>
}
