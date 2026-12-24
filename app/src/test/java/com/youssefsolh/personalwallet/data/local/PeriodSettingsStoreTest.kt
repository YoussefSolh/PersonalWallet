package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class PeriodSettingsStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val store by lazy {
        PeriodSettingsStore(
            ApplicationProvider.getApplicationContext<Context>(),
            PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") }
        )
    }

    @Test
    fun `the month starts on the 1st until another day is chosen`() = runBlocking {
        assertThat(store.monthStartDay.first()).isEqualTo(1)
        assertThat(store.isMonthStartDayChosen.first()).isFalse()
        // It can be chosen, too
        store.setMonthStartDay(1)
        assertThat(store.isMonthStartDayChosen.first()).isTrue()
        store.setMonthStartDay(27)
        assertThat(store.monthStartDay.first()).isEqualTo(27)
        store.setMonthStartDay(40)
        assertThat(store.monthStartDay.first()).isEqualTo(31)
    }

    @Test
    fun `whoever watches the periods gets the new ones`() = runBlocking {
        GetPeriodsUseCase(store).observe().test {
            assertThat(awaitItem().monthStartDay).isEqualTo(1)
            store.setMonthStartDay(5)
            assertThat(awaitItem().monthStartDay).isEqualTo(5)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the first day of the week is that of the phone's region, whatever language the app is in`() {
        val language = Locale.getDefault()
        try {
            RuntimeEnvironment.setQualifiers("en-rGB")
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertThat(store.firstDayOfWeek()).isEqualTo(Calendar.MONDAY)
            RuntimeEnvironment.setQualifiers("en-rUS")
            assertThat(store.firstDayOfWeek()).isEqualTo(Calendar.SUNDAY)
        } finally {
            Locale.setDefault(language)
        }
    }
}
