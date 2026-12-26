package com.youssefsolh.personalwallet.data.reminders

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.data.local.AndroidKeyVault
import com.youssefsolh.personalwallet.data.local.KeyVault
import com.youssefsolh.personalwallet.data.local.SealedText
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderSettingsStore(private val store: DataStore<Preferences>, vault: KeyVault) : ReminderStore {

    @Inject constructor(store: DataStore<Preferences>) : this(store, AndroidKeyVault)

    private val note = SealedText(vault, alias = "told_reminders")

    override val settings: Flow<ReminderSettings> = store.data.map(::read).distinctUntilChanged()

    override suspend fun update(change: (ReminderSettings) -> ReminderSettings) {
        store.edit { stored ->
            val changed = change(read(stored))
            stored[BILLS] = changed.bills
            stored[DEBTS] = changed.debts
            // The switch of the earlier versions goes along with it
            stored[CARDS] = changed.card.isOn
            stored[CARD_PLAN] = changed.card.toText()
            stored[DAYS_BEFORE] = changed.daysBefore
            stored[ADDED] = changed.added
            stored[LOW_BALANCE] = changed.lowBalance
            stored[RUNS_SHORT] = changed.runsShort
            stored[EVENING] = changed.evening
            stored[MORNING_TIME] = changed.morningTime
            stored[EVENING_TIME] = changed.eveningTime
        }
    }

    private fun read(stored: Preferences): ReminderSettings {
        val default = ReminderSettings()
        return ReminderSettings(
            bills = stored[BILLS] ?: default.bills,
            debts = stored[DEBTS] ?: default.debts,
            card = CardReminderPlan.from(stored[CARD_PLAN]) ?: earlierPlan(stored) ?: default.card,
            daysBefore = stored[DAYS_BEFORE]?.takeIf { it in ReminderSettings.DAYS_BEFORE } ?: default.daysBefore,
            added = stored[ADDED] ?: default.added,
            lowBalance = stored[LOW_BALANCE] ?: default.lowBalance,
            // Who wants to hear of no low balance has said so before there was a warning
            runsShort = stored[RUNS_SHORT] ?: stored[LOW_BALANCE] ?: default.runsShort,
            evening = stored[EVENING] ?: default.evening,
            morningTime = stored[MORNING_TIME]?.takeIf { it in ReminderSettings.MINUTES_OF_DAY } ?: default.morningTime,
            eveningTime = stored[EVENING_TIME]?.takeIf { it in ReminderSettings.MINUTES_OF_DAY } ?: default.eveningTime
        )
    }

    /**
     * What the user had chosen before there were plans. All settings were written together, so without this number nobody
     * has ever changed one, and what the app suggests now holds.
     */
    private fun earlierPlan(stored: Preferences): CardReminderPlan? = stored[DAYS_BEFORE]?.let { days ->
        CardReminderPlan.asBefore(isOn = stored[CARDS] ?: true, daysBefore = days.takeIf { it in ReminderSettings.DAYS_BEFORE } ?: 0)
    }

    override suspend fun lastDailyRun(): Long? = store.data.first()[LAST_DAILY_RUN]

    override suspend fun setLastDailyRun(day: Long) {
        store.edit { it[LAST_DAILY_RUN] = day }
    }

    override suspend fun lastTold(): Long? = store.data.first()[LAST_TOLD]

    override suspend fun setLastTold(day: Long) {
        store.edit { it[LAST_TOLD] = day }
    }

    override suspend fun toldOn(day: Long): Set<String> {
        val stored = store.data.first()
        val sealed = stored[TOLD]?.takeIf { stored[TOLD_ON] == day } ?: return emptySet()
        return withContext(Dispatchers.IO) { note.open(sealed) }.orEmpty().lines().filterTo(mutableSetOf()) { it.isNotEmpty() }
    }

    override suspend fun setToldOn(day: Long, contents: Set<String>) {
        val sealed = withContext(Dispatchers.IO) { runCatching { note.seal(contents.joinToString("\n")) } }
            .onFailure { Log.w("ReminderSettingsStore", "What was told can't be noted down: ${it.javaClass.simpleName}") }
            .getOrNull()
        store.edit {
            it.remove(OPEN_TOLD)
            if (sealed == null) it.remove(TOLD) else it[TOLD] = sealed
            it[TOLD_ON] = day
        }
    }

    override suspend fun forgetTold(today: Long) {
        val stored = store.data.first()
        val isOver = stored[TOLD_ON].let { it != null && it != today }
        if (!isOver && OPEN_TOLD !in stored) return
        store.edit {
            it.remove(OPEN_TOLD)
            if (isOver) {
                it.remove(TOLD)
                it.remove(TOLD_ON)
            }
        }
        if (isOver) withContext(Dispatchers.IO) { note.forgetKey() }
    }

    /** When all data is deleted. The note itself goes with the settings, on whatever day it is from, so a key that stays opens nothing. */
    suspend fun forgetNoteKey() = withContext(Dispatchers.IO) { note.forgetKey() }

    override suspend fun lastEvening(): Long? = store.data.first()[LAST_EVENING]

    override suspend fun setLastEvening(day: Long) {
        store.edit { it[LAST_EVENING] = day }
    }

    private companion object {
        val BILLS = booleanPreferencesKey("reminders_bills")
        val DEBTS = booleanPreferencesKey("reminders_debts")
        val CARDS = booleanPreferencesKey("reminders_cards")
        val CARD_PLAN = stringPreferencesKey("reminders_card_plan")
        val DAYS_BEFORE = intPreferencesKey("reminders_days_before")
        val ADDED = booleanPreferencesKey("reminders_added")
        val LOW_BALANCE = booleanPreferencesKey("reminders_low_balance")
        val RUNS_SHORT = booleanPreferencesKey("reminders_runs_short")
        val EVENING = booleanPreferencesKey("reminders_evening")
        val MORNING_TIME = intPreferencesKey("reminders_morning_time")
        val EVENING_TIME = intPreferencesKey("reminders_evening_time")
        val LAST_DAILY_RUN = longPreferencesKey("reminders_last_daily_run")
        val LAST_TOLD = longPreferencesKey("reminders_last_told")
        val TOLD_ON = longPreferencesKey("reminders_told_on")
        val TOLD = stringPreferencesKey("reminders_told_sealed")

        /** Not sealed. It is only removed. */
        val OPEN_TOLD = stringSetPreferencesKey("reminders_told")
        val LAST_EVENING = longPreferencesKey("reminders_last_evening")
    }
}
