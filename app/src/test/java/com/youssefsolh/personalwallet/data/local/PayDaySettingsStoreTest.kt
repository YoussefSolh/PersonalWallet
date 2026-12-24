package com.youssefsolh.personalwallet.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.left.PayDay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PayDaySettingsStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val settings by lazy { PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") } }
    private val store by lazy { PayDaySettingsStore(settings) }

    @Test
    fun `nothing is chosen until the user says it, and every choice is kept`() = runBlocking {
        assertThat(store.payDay.first()).isNull()
        val choices = listOf(
            PayDay.MonthStart, PayDay.DayOfMonth(1), PayDay.DayOfMonth(31), PayDay.EveryWeeks(1, 20_532L), PayDay.EveryWeeks(2, -3L),
            PayDay.Income("3f2a:salary"), PayDay.NextIncome
        )
        for (choice in choices) {
            store.setPayDay(choice)
            assertThat(store.payDay.first()).isEqualTo(choice)
        }
    }

    @Test
    fun `what nobody can read counts as not chosen`() = runBlocking {
        for (text in listOf("", "day:", "day:0", "day:32", "day:x", "weeks:3:20532", "weeks:2", "weeks:2:", "weeks:x:1", "something else")) {
            settings.edit { it[stringPreferencesKey("pay_day")] = text }
            assertWithMessage(text).that(store.payDay.first()).isNull()
        }
    }

    @Test
    fun `it is on Home until the user sends it away, and can come back`() = runBlocking {
        assertThat(store.isOnHome.first()).isTrue()
        store.setOnHome(false)
        assertThat(store.isOnHome.first()).isFalse()
        store.setOnHome(true)
        assertThat(store.isOnHome.first()).isTrue()
    }
}
