package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedCurrency
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class CurrencyViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val currencyRepository: CurrencyRepository = mockk()
    private val setDefault: SetDefaultCurrencyUseCase = mockk()
    private val updateRates: UpdateExchangeRatesUseCase = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)
    private val delete: DeleteCurrencyUseCase = mockk()
    private val savedEntries = SavedEntries()
    private val viewModel by lazy {
        CurrencyViewModel(currencyRepository, setDefault, updateRates, delete, userPreferences, savedEntries)
    }
    private val state get() = viewModel.uiState.value
    private val skippedRates = MutableStateFlow(emptyList<SkippedRate>())

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { currencyRepository.getAllCurrencies() } returns flowOf(emptyList())
        every { userPreferences.autoRates } returns flowOf(false)
        every { userPreferences.ratesUpdatedAt } returns flowOf(null)
        every { userPreferences.skippedRates } returns skippedRates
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
        coVerify { userPreferences.setRatesUpdatedAt(any(), emptyList()) }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.rates_updated))
        assertThat(state.isUpdatingRates).isFalse()
    }

    @Test
    fun `on a phone that is full the rates count, and only the switch can not be turned`() = runTest(testDispatcher) {
        coEvery { updateRates(any()) } returns Result.success(UpdateExchangeRatesUseCase.Outcome(2, emptyList()))
        coEvery { userPreferences.setRatesUpdatedAt(any(), any()) } throws IOException("No space left on device")
        coEvery { userPreferences.setAutoRates(any()) } throws IOException("No space left on device")
        viewModel.updateRates()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.rates_updated))
        assertThat(state.isUpdatingRates).isFalse()

        viewModel.setAutoRates(false)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_storage_full))
    }

    @Test
    fun `a failed update says so and is not remembered as done`() = runTest(testDispatcher) {
        coEvery { updateRates(any()) } returns Result.failure(UnknownHostException("host"))
        viewModel.updateRates()
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_network))
        coVerify(exactly = 0) { userPreferences.setRatesUpdatedAt(any(), any()) }
    }

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val lbp = Currency(code = "LBP", name = "Lebanese Pound", symbol = "ل.ل", exchangeRateToDefault = BigDecimal("1500"))
    private val jump = SkippedRate("LBP", "USD", BigDecimal("89500"))

    @Test
    fun `a rate that was skipped is named, kept and shown next to the saved one`() = runTest(testDispatcher) {
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, lbp))
        coEvery { userPreferences.setRatesUpdatedAt(any(), any()) } answers { skippedRates.value = secondArg() }
        coEvery { updateRates(any()) } returns
            Result.success(UpdateExchangeRatesUseCase.Outcome(updated = 1, unknown = listOf("XYZ"), skipped = listOf(jump)))
        viewModel.updateRates()
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.rates_updated_except_skipped, listOf("LBP")))
        assertThat(state.ratesToCheck).containsExactly(lbp to jump)
    }

    @Test
    fun `the user can take over the rate that was skipped`() = runTest(testDispatcher) {
        coEvery { updateRates.useSkipped(jump, any()) } returns Result.success(Unit)
        viewModel.useSkippedRate(jump)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.rates_skipped_used, listOf("LBP")))
    }

    @Test
    fun `a skipped rate is no longer shown once it does not matter`() {
        fun toCheck(vararg currencies: Currency) =
            CurrencyUiState(currencies = currencies.toList(), skippedRates = listOf(jump)).ratesToCheck

        assertThat(toCheck(usd, lbp)).hasSize(1)
        assertThat(toCheck(usd)).isEmpty()
        assertThat(toCheck(usd, lbp.copy(isManualRate = true))).isEmpty()
        assertThat(toCheck(usd, lbp.copy(exchangeRateToDefault = BigDecimal("89500")))).isEmpty()
        val eur = Currency(code = "EUR", name = "Euro", symbol = "€", isDefault = true)
        assertThat(toCheck(usd.copy(isDefault = false), eur, lbp)).isEmpty()
        assertThat(toCheck()).isEmpty()
    }

    @Test
    fun `choosing the default and deleting say how it went`() = runTest(testDispatcher) {
        coEvery { setDefault("EUR") } returns Result.success(Unit)
        viewModel.setDefault("EUR")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.currency_default_changed, listOf("EUR")))

        val pound = DeletedCurrency(Currency(code = "GBP", name = "Pound", symbol = "£"), defaultCode = "EUR")
        coEvery { delete("GBP") } returns Result.success(pound)
        coEvery { delete.undo(pound) } returns Result.success(true)
        viewModel.delete("GBP")
        advanceUntilIdle()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(UiText.Resource(R.string.deleted_notice, listOf("GBP")))
        assertThat(notice.undo!!.act()).isTrue()

        coEvery { delete("EUR") } returns Result.failure(DomainException(DomainError.CURRENCY_IN_USE))
        viewModel.delete("EUR")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_currency_in_use))
    }
}
