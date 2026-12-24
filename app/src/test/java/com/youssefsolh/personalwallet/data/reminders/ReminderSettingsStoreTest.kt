package com.youssefsolh.personalwallet.data.reminders

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReminderSettingsStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val preferences by lazy { PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") } }
    private val store by lazy { ReminderSettingsStore(preferences) }

    @Test
    fun `it starts with sensible settings and keeps what was changed`() = runBlocking {
        assertThat(store.settings.first()).isEqualTo(ReminderSettings())

        val changed = ReminderSettings(
            bills = false, debts = false, daysBefore = 7, added = false, evening = true, morningTime = 0, eveningTime = 1439
        )
        store.update { changed }
        assertThat(store.settings.first()).isEqualTo(changed)

        store.update { it.copy(bills = true) }
        assertThat(store.settings.first()).isEqualTo(changed.copy(bills = true))
    }

    @Test
    fun `values that make no sense are left out`() = runBlocking {
        preferences.edit {
            it[intPreferencesKey("reminders_days_before")] = 400
            it[intPreferencesKey("reminders_morning_time")] = 1440
            it[intPreferencesKey("reminders_evening_time")] = -1
        }
        assertThat(store.settings.first()).isEqualTo(ReminderSettings())
    }

    @Test
    fun `it remembers the last runs, each on its own`() = runBlocking {
        assertThat(store.lastDailyRun()).isNull()
        assertThat(store.lastEvening()).isNull()
        store.setLastDailyRun(20_000)
        assertThat(store.lastDailyRun()).isEqualTo(20_000)
        assertThat(store.lastEvening()).isNull()
        store.setLastEvening(20_001)
        assertThat(store.lastDailyRun()).isEqualTo(20_000)
        assertThat(store.lastEvening()).isEqualTo(20_001)
    }
}
