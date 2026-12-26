package com.youssefsolh.personalwallet.data.reminders

import com.youssefsolh.personalwallet.data.local.KeyVault
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.NewBill
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ReminderSettingsStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val preferences by lazy { PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") } }
    private val store by lazy { ReminderSettingsStore(preferences, FakeKeyVault()) }

    @Test
    fun `it starts with sensible settings and keeps what was changed`() = runBlocking {
        assertThat(store.settings.first()).isEqualTo(ReminderSettings())

        val changed = ReminderSettings(
            bills = false, debts = false, card = CardReminderPlan(untilPaid = true, kind = AlertKind.QUIET), daysBefore = 7, added = false, evening = true, morningTime = 0, eveningTime = 1439
        )
        store.update { changed }
        assertThat(store.settings.first()).isEqualTo(changed)

        store.update { it.copy(bills = true) }
        assertThat(store.settings.first()).isEqualTo(changed.copy(bills = true))
    }

    @Test
    fun `whoever has chosen something in an earlier version keeps it for the bills of cards`() = runBlocking {
        val (cards, days) = booleanPreferencesKey("reminders_cards") to intPreferencesKey("reminders_days_before")
        preferences.edit { it[days] = 7 }
        assertThat(store.settings.first().card).isEqualTo(CardReminderPlan(newBill = NewBill.NOTHING, daysBefore = setOf(7, 0)))
        assertThat(store.settings.first().daysBefore).isEqualTo(7)
        preferences.edit { it[days] = 0; it[cards] = false }
        assertThat(store.settings.first().card).isEqualTo(CardReminderPlan(isOn = false, newBill = NewBill.NOTHING, daysBefore = setOf(0)))

        // Another setting is changed, and this one stays
        val before = store.settings.first().card
        store.update { it.copy(daysBefore = 3) }
        assertThat(store.settings.first().card).isEqualTo(before)
    }

    @Test
    fun `whoever has never changed anything gets what is suggested now, and keeps it`() = runBlocking {
        assertThat(store.settings.first().card).isEqualTo(CardReminderPlan())
        store.update { it.copy(bills = false) }
        assertThat(store.settings.first().card).isEqualTo(CardReminderPlan())
    }

    @Test
    fun `values that make no sense are left out`() = runBlocking {
        preferences.edit {
            it[intPreferencesKey("reminders_days_before")] = 400
            it[intPreferencesKey("reminders_morning_time")] = 1440
            it[intPreferencesKey("reminders_evening_time")] = -1
        }
        assertThat(store.settings.first()).isEqualTo(ReminderSettings(card = CardReminderPlan.asBefore(isOn = true, daysBefore = 0)))
    }

    @Test
    fun `it remembers the last runs, each on its own`() = runBlocking {
        assertThat(store.lastDailyRun()).isNull()
        assertThat(store.lastEvening()).isNull()
        store.setLastDailyRun(20_000)
        assertThat(store.lastDailyRun()).isEqualTo(20_000)
        assertThat(store.lastEvening()).isNull()
        assertThat(store.lastTold()).isNull()
        store.setLastTold(19_999)
        assertThat(store.lastTold()).isEqualTo(19_999)
        store.setLastEvening(20_001)
        assertThat(store.lastDailyRun()).isEqualTo(20_000)
        assertThat(store.lastEvening()).isEqualTo(20_001)
    }

    @Test
    fun `what was told is known for that day only`() = runBlocking<Unit> {
        assertThat(store.toldOn(5)).isEmpty()
        store.setToldOn(5, setOf("a", "b"))
        assertThat(store.toldOn(5)).containsExactly("a", "b")
        assertThat(store.toldOn(6)).isEmpty()
    }

    private suspend fun noted() = preferences.data.first().asMap().filterKeys { it.name.startsWith("reminders_told") }

    @Test
    fun `what was told is sealed, and goes when the day is over`() = runBlocking<Unit> {
        store.setToldOn(5, setOf("bill of today"))
        assertThat(noted().values.joinToString()).doesNotContain("bill")
        store.forgetTold(today = 5)
        assertThat(store.toldOn(5)).containsExactly("bill of today")
        store.forgetTold(today = 6)
        assertThat(noted()).isEmpty()
        assertThat(store.toldOn(5)).isEmpty()
    }

    @Test
    fun `a note that is not sealed is removed at once`() = runBlocking<Unit> {
        preferences.edit { it[stringSetPreferencesKey("reminders_told")] = setOf("a") }
        store.forgetTold(today = 5)
        assertThat(noted()).isEmpty()
    }

    @Test
    fun `without a key nothing is noted`() = runBlocking<Unit> {
        val broken = object : KeyVault by FakeKeyVault() {
            override fun create(alias: String) = throw IllegalStateException("no Keystore")
        }
        val store = ReminderSettingsStore(preferences, broken)
        store.setToldOn(5, setOf("bill of today"))
        assertThat(store.toldOn(5)).isEmpty()
        assertThat(noted().values.joinToString()).doesNotContain("bill")
    }
}
