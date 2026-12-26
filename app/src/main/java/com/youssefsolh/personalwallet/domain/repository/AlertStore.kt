package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow

/** What the user has done about the things the app has told. The things themselves come from the data and are kept nowhere. */
data class AlertMarks(
    /** Keys of what was on the screen of notifications, see Alert. */
    val seen: Set<String> = emptySet(),
    /** Keys of what the user has cleared there. */
    val cleared: Set<String> = emptySet(),
    /** For bills of cards that were put off: the day on which they come back. */
    val putOff: Map<String, Long> = emptyMap(),
    /** For bills of cards that the user has dealt with: the transfer that was written down for it. */
    val answered: Map<String, String> = emptyMap(),
    /** Ids of accounts whose low balance was told of, as long as it is low. */
    val toldLow: Set<String> = emptySet(),
    /** Keys of what is told of only once, see Alert, with the day on which it was told: money that runs short, free trials that end. */
    val told: Map<String, Long> = emptyMap()
)

interface AlertStore {
    val marks: Flow<AlertMarks>

    suspend fun markSeen(keys: Collection<String>)

    suspend fun clear(keys: Collection<String>)

    /** Takes [clear] back. */
    suspend fun putBack(keys: Collection<String>)

    suspend fun putOff(billKeys: Collection<String>, day: Long)

    /** The bill does not come back by itself on the day it was put off to. */
    suspend fun setAnswered(billKey: String, transactionId: String)

    suspend fun setToldLow(accountIds: Set<String>)

    suspend fun setTold(keys: Map<String, Long>)

    /** Forgets the marks of everything that is not there any more. [current] are the keys of all that is, on the day [today]. */
    suspend fun forgetOthers(current: Set<String>, today: Long)

    /** Whether the user was asked for the permission to show notifications, other than by switching something on. */
    suspend fun wasAsked(): Boolean

    /** Also the end of what [setToAsk] has begun. */
    suspend fun setAsked()

    /** There is a reason to ask that question, and the moment for it has not come yet. */
    val isToAsk: Flow<Boolean>

    suspend fun setToAsk()
}
