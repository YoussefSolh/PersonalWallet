package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** What the settings file remembers about exchange rates. */
@RunWith(RobolectricTestRunner::class)
class RateSettingsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences = UserPreferences(context, context.dataStore)

    @Test
    fun `an update leaves its time and the rates it skipped, and an attempt can be taken back`() = runBlocking {
        val pound = SkippedRate("LBP", "USD", BigDecimal("8.95E+4"))
        val bitcoin = SkippedRate("BTC", "USD", BigDecimal("0.0000103452"))

        preferences.setRatesUpdatedAt(5L, listOf(pound, bitcoin))
        assertThat(preferences.ratesUpdatedAt.first()).isEqualTo(5L)
        assertThat(preferences.ratesTriedAt.first()).isEqualTo(5L)
        assertThat(preferences.skippedRates.first()).containsExactly(pound, bitcoin)

        // An attempt says nothing about the rates that are there
        preferences.setRatesTriedAt(9L)
        assertThat(preferences.ratesTriedAt.first()).isEqualTo(9L)
        assertThat(preferences.ratesUpdatedAt.first()).isEqualTo(5L)
        assertThat(preferences.skippedRates.first()).hasSize(2)
        preferences.setRatesTriedAt(null)
        assertThat(preferences.ratesTriedAt.first()).isNull()

        preferences.setRatesUpdatedAt(10L, emptyList())
        assertThat(preferences.skippedRates.first()).isEmpty()
    }
}
