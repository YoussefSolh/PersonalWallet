package com.youssefsolh.personalwallet.presentation.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.presentation.navigation.CurrenciesRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal

class RatesToCheckNoticeTest {

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val lbp = Currency(code = "LBP", name = "Lebanese Pound", symbol = "LL", exchangeRateToDefault = BigDecimal("1500"))
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.9"))

    private val currencies = MutableStateFlow(listOf(usd, lbp, eur))
    private val skipped = MutableStateFlow(emptyList<SkippedRate>())

    /** The settings, in memory. */
    private val settings = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
    private val userPreferences: UserPreferences = mockk { every { skippedRates } returns skipped }
    private val repository: CurrencyRepository = mockk { every { getAllCurrencies() } returns currencies }
    private val source = RatesToCheckNotice(userPreferences, repository, settings)

    private suspend fun notice() = source.observe().first()
    private fun rate(code: String, rate: String) = SkippedRate(code, "USD", BigDecimal(rate))

    @Test
    fun `Home names the currencies and leads to them`() = runTest {
        assertThat(notice()).isNull()

        skipped.value = listOf(rate("EUR", "9"), rate("LBP", "89500"))

        assertThat(notice()?.text).isEqualTo(UiText.Resource(R.string.rates_updated_except_skipped, listOf("EUR, LBP")))
        assertThat(notice()?.destination).isEqualTo(CurrenciesRoute)
    }

    @Test
    fun `once the user has decided there is nothing left to tell`() = runTest {
        skipped.value = listOf(rate("LBP", "89500"))
        currencies.value = listOf(usd, lbp.copy(exchangeRateToDefault = BigDecimal("89500")), eur)
        assertThat(notice()).isNull()
    }

    @Test
    fun `a closed notice stays away until there is something new`() = runTest {
        skipped.value = listOf(rate("LBP", "89500"))
        source.onDismissed()
        assertThat(notice()).isNull()

        // The next day, much the same
        skipped.value = listOf(rate("LBP", "89720"))
        assertThat(notice()).isNull()

        skipped.value = listOf(rate("LBP", "89720"), rate("EUR", "9"))
        assertThat(notice()).isNotNull()
        source.onDismissed()
        skipped.value = listOf(rate("LBP", "900000"))
        assertThat(notice()).isNotNull()
    }
}
