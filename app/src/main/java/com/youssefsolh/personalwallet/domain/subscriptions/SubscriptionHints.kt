package com.youssefsolh.personalwallet.domain.subscriptions

import kotlinx.coroutines.flow.Flow

/** What the user has answered to the suggestions. */
interface SubscriptionHints {
    /** Ids of recurring transactions that are no subscriptions. */
    val declined: Flow<Set<String>>

    /** [existing] are the ids of all recurring transactions: what is not one of them is forgotten. */
    suspend fun decline(ruleId: String, existing: Set<String>)

    suspend fun undoDecline(ruleId: String)
}
