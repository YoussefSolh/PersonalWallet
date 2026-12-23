package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class CurrencyViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val currencyRepository: CurrencyRepository = mockk()
    private val setDefault: SetDefaultCurrencyUseCase = mockk()
    private val updateRates: UpdateExchangeRatesUseCase = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)
    private val viewModel by lazy { CurrencyViewModel(currencyRepository, setDefault, updateRates, userPreferences) }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { currencyRepository.getAllCurrencies() } returns flowOf(emptyList())
        every { userPreferences.autoRates } returns flowOf(false)
        every { userPreferences.ratesUpdatedAt } returns flowOf(null)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing is downloaded until the user asks`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        coVerify(exactly = 0) { updateRates(any()) }
    }

    @Test
    fun `turning daily updates on updates once right away`() = runTest(testDispatcher) {
        coEvery { updateRates(any()) } returns Result.success(UpdateExchangeRatesUseCase.Outcome(2, emptyList()))
        viewModel.setAutoRates(true)
        viewModel.updateRates()
        advanceUntilIdle()

        coVerify(exactly = 1) { updateRates(any()) }
        coVerify { userPreferences.setAutoRates(true) }
        coVerify { userPreferences.setRatesUpdatedAt(any()) }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.rates_updated))
        assertThat(state.isUpdatingRates).isFalse()
    }

    @Test
    fun `a failed update says so and is not remembered as done`() = runTest(testDispatcher) {
        coEvery { updateRates(any()) } returns Result.failure(UnknownHostException("host"))
        viewModel.updateRates()
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_network))
        coVerify(exactly = 0) { userPreferences.setRatesUpdatedAt(any()) }
    }

    @Test
    fun `choosing the default and deleting say how it went`() = runTest(testDispatcher) {
        coEvery { setDefault("EUR") } returns Result.success(Unit)
        viewModel.setDefault("EUR")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.currency_default_changed, listOf("EUR")))

        coEvery { currencyRepository.deleteCurrency("GBP") } returns Result.success(Unit)
        viewModel.delete("GBP")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.currency_deleted, listOf("GBP")))

        coEvery { currencyRepository.deleteCurrency("EUR") } returns Result.failure(DomainException(DomainError.CURRENCY_IN_USE))
        viewModel.delete("EUR")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_currency_in_use))
    }
}
