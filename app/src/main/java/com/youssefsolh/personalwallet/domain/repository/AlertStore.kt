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
    val answered: Map<String, String> = emptyMap()
)

interface AlertStore {
    val marks: Flow<AlertMarks>

    suspend fun markSeen(keys: Collection<String>)

    suspend fun clear(keys: Collection<String>)

    /** Takes [clear] back. */
    suspend fun putBack(keys: Collection<String>)

    suspend fun putOff(billKeys: Collection<String>, day: Long)

    suspend fun setAnswered(billKey: String, transactionId: String)

    /** Forgets the marks of everything that is not there any more. [current] are the keys of all that is, on the day [today]. */
    suspend fun forgetOthers(current: Set<String>, today: Long)

    /** Whether the user was asked for the permission to show notifications, other than by switching something on. */
    suspend fun wasAsked(): Boolean

    suspend fun setAsked()
}

/** The plans that single cards have. */
interface CardPlans {
    /** By the id of the card, as text, see CardReminderPlan. */
    fun observe(): Flow<Map<String, String>>

    /** Null for a card that goes along with all others. */
    suspend fun set(cardId: String, plan: String?)
}
