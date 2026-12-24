package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.LocaleRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class AddCurrencyViewModelTest {

    @get:Rule
    val locale = LocaleRule()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val currencyRepository: CurrencyRepository = mockk(relaxed = true)
    private val viewModel by lazy { AddCurrencyViewModel(currencyRepository) }
    private val state get() = viewModel.uiState.value

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true, isSystemCurrency = true)
    private val eur = Currency(
        code = "EUR",
        name = "Euro",
        symbol = "€",
        exchangeRateToDefault = BigDecimal("0.92"),
        lastRateUpdate = 5
    )

    @Before
    fun setup() {
        coEvery { currencyRepository.getDefaultCurrencySync() } returns usd
        coEvery { currencyRepository.getCurrencyByCode(any()) } returns null
        coEvery { currencyRepository.getCurrencyByCode("EUR") } returns eur
        coEvery { currencyRepository.getCurrencyByCode("USD") } returns usd
    }

    private fun fill(code: String = "gbp", name: String = "British Pound", symbol: String = "£", rate: String = "0.79") {
        viewModel.onCodeChanged(code)
        viewModel.onNameChanged(name)
        viewModel.onSymbolChanged(symbol)
        viewModel.onRateChanged(rate)
    }

    @Test
    fun `every problem is shown next to its field`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        fill(code = "G1", name = " ", symbol = "", rate = "0")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.codeError).isEqualTo(UiText.Resource(R.string.error_currency_code))
        assertThat(state.nameError).isEqualTo(UiText.Resource(R.string.error_currency_name_required))
        assertThat(state.symbolError).isEqualTo(UiText.Resource(R.string.error_currency_symbol_required))
        assertThat(state.rateError).isEqualTo(UiText.Resource(R.string.error_rate_not_positive))
        coVerify(exactly = 0) { currencyRepository.insertCurrency(any()) }
    }

    @Test
    fun `a rate that could be read two ways is refused`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        fill(rate = "89,500")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.rateError).isEqualTo(UiText.Resource(R.string.error_amount_unclear, listOf("1,250.50")))
        assertThat(state.rateValue).isNull()
    }

    @Test
    fun `tapping save twice adds one currency`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        fill()
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.isSaved).isTrue()
        coVerify(exactly = 1) {
            currencyRepository.insertCurrency(
                match { it.code == "GBP" && it.exchangeRateToDefault.compareTo(BigDecimal("0.79")) == 0 }
            )
        }
    }

    @Test
    fun `a code that is taken is refused`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        fill(code = "EUR")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.codeError).isEqualTo(UiText.Resource(R.string.error_currency_exists))
        assertThat(state.isSaved).isFalse()
    }

    @Test
    fun `renaming a currency leaves its rate and the time of the rate alone`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        viewModel.onNameChanged("Euros")
        viewModel.save()
        advanceUntilIdle()

        coVerify {
            currencyRepository.updateCurrency(match { it.name == "Euros" && it.lastRateUpdate == 5L && !it.isManualRate })
        }
    }

    @Test
    fun `the default currency keeps a rate of one`() = runTest(testDispatcher) {
        viewModel.start("USD")
        advanceUntilIdle()
        assertThat(state.isDefault).isTrue()
        viewModel.onRateChanged("5")
        viewModel.save()
        advanceUntilIdle()

        coVerify { currencyRepository.updateCurrency(match { it.exchangeRateToDefault.compareTo(BigDecimal.ONE) == 0 }) }
    }

    @Test
    fun `typing a rate makes it the user's own`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        assertThat(state.isOnlineRate).isTrue()
        viewModel.onRateChanged("0.95")
        assertThat(state.isOnlineRate).isFalse()
        viewModel.save()
        advanceUntilIdle()

        coVerify { currencyRepository.updateCurrency(match { it.isManualRate }) }
    }

    @Test
    fun `a rate that arrived while the form was open is kept`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        val updated = currencyRepository.getCurrencyByCode("EUR")!!.copy(exchangeRateToDefault = BigDecimal("0.81"), lastRateUpdate = 9L)
        coEvery { currencyRepository.getCurrencyByCode("EUR") } returns updated
        viewModel.onNameChanged("Euros")
        viewModel.save()
        advanceUntilIdle()

        coVerify {
            currencyRepository.updateCurrency(
                match { it.name == "Euros" && it.exchangeRateToDefault == BigDecimal("0.81") && it.lastRateUpdate == 9L }
            )
        }
    }
}
