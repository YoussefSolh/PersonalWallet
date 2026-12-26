package com.youssefsolh.personalwallet.data.reminders

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Holds ids and days only, no name and no amount. */
@Singleton
class AlertMarksStore @Inject constructor(private val store: DataStore<Preferences>) : AlertStore {

    override val marks: Flow<AlertMarks> = store.data.map { stored ->
        AlertMarks(
            seen = stored[SEEN].orEmpty(),
            cleared = stored[CLEARED].orEmpty(),
            putOff = stored[PUT_OFF].orEmpty().days(),
            answered = stored[ANSWERED].orEmpty().pairs().toMap(),
            toldLow = stored[TOLD_LOW].orEmpty(),
            toldShort = stored[TOLD_SHORT].orEmpty().days()
        )
    }.distinctUntilChanged()

    override suspend fun markSeen(keys: Collection<String>) = change(SEEN) { it + keys }

    override suspend fun clear(keys: Collection<String>) = change(CLEARED) { it + keys }

    override suspend fun putBack(keys: Collection<String>) = change(CLEARED) { it - keys.toSet() }

    override suspend fun putOff(billKeys: Collection<String>, day: Long) =
        change(PUT_OFF) { stored -> stored.without(billKeys) + billKeys.map { "$it$BETWEEN$day" } }

    override suspend fun setAnswered(billKey: String, transactionId: String) {
        store.edit { stored ->
            stored[ANSWERED] = stored[ANSWERED].orEmpty().without(listOf(billKey)) + "$billKey$BETWEEN$transactionId"
            stored[PUT_OFF] = stored[PUT_OFF].orEmpty().without(listOf(billKey))
        }
    }

    override suspend fun setToldLow(accountIds: Set<String>) = change(TOLD_LOW) { accountIds }

    override suspend fun setToldShort(keys: Map<String, Long>) =
        change(TOLD_SHORT) { keys.mapTo(mutableSetOf()) { (key, day) -> "$key$BETWEEN$day" } }

    override suspend fun forgetOthers(current: Set<String>, today: Long) {
        store.edit { stored ->
            stored[SEEN] = stored[SEEN].orEmpty() intersect current
            stored[CLEARED] = stored[CLEARED].orEmpty() intersect current
            // A day that is long over reminds of nothing any more
            stored[PUT_OFF] = stored[PUT_OFF].orEmpty().filterTo(mutableSetOf()) { entry ->
                (entry.substringAfterLast(BETWEEN).toLongOrNull() ?: 0) >= today - KEPT_DAYS
            }
            // The key ends with the day on which the bill was made
            stored[ANSWERED] = stored[ANSWERED].orEmpty().filterTo(mutableSetOf()) { entry ->
                (entry.substringBeforeLast(BETWEEN).substringAfterLast('/').toLongOrNull() ?: 0) >= today - KEPT_DAYS
            }
        }
    }

    override suspend fun wasAsked(): Boolean = store.data.first()[ASKED] == true

    override suspend fun setAsked() {
        store.edit {
            it[ASKED] = true
            it.remove(TO_ASK)
        }
    }

    override val isToAsk: Flow<Boolean> = store.data.map { it[TO_ASK] == true }.distinctUntilChanged()

    override suspend fun setToAsk() {
        store.edit { it[TO_ASK] = true }
    }

    private suspend fun change(key: Preferences.Key<Set<String>>, change: (Set<String>) -> Set<String>) {
        store.edit { it[key] = change(it[key].orEmpty()) }
    }

    private fun Set<String>.without(keys: Collection<String>) = filterTo(mutableSetOf()) { it.substringBeforeLast(BETWEEN) !in keys }

    private fun Set<String>.days(): Map<String, Long> = pairs().mapNotNull { (key, day) -> day.toLongOrNull()?.let { key to it } }.toMap()

    private fun Set<String>.pairs() = map { it.substringBeforeLast(BETWEEN) to it.substringAfterLast(BETWEEN) }

    private companion object {
        val SEEN = stringSetPreferencesKey("alerts_seen")
        val CLEARED = stringSetPreferencesKey("alerts_cleared")
        val PUT_OFF = stringSetPreferencesKey("alerts_put_off")
        val ANSWERED = stringSetPreferencesKey("alerts_answered")
        val TOLD_LOW = stringSetPreferencesKey("alerts_told_low")
        val TOLD_SHORT = stringSetPreferencesKey("alerts_told_short")
        val ASKED = booleanPreferencesKey("alerts_permission_asked")
        val TO_ASK = booleanPreferencesKey("alerts_permission_to_ask")

        /** In no id and in no number. */
        const val BETWEEN = '|'

        /** Longer than a bill is ever told of by itself, so an unpaid one that was answered stays quiet. */
        const val KEPT_DAYS = 2 * 366
    }
}
