package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.MissingSecondRate
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.LocaleRule
import kotlinx.coroutines.CompletableDeferred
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
import java.io.FileNotFoundException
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

    private val store = InMemoryWalletStore()
    private var answer = CompletableDeferred(
        Result.success(mapOf("USD" to BigDecimal.ONE, "KWD" to BigDecimal("0.3071"), "EUR" to BigDecimal("0.95")))
    )
    private val viewModel by lazy {
        AddCurrencyViewModel(
            store.currencyRepository,
            AddCurrencyUseCase(store.currencyRepository, store.runner),
            GetOnlineRateUseCase(
                object : ExchangeRateSource {
                    override suspend fun latestRates() = answer.await()
                },
                store.currencyRepository
            )
        )
    }
    private val state get() = viewModel.uiState.value

    private val eur = Currency(
        code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"), createdAt = 1L, lastRateUpdate = 5L
    )

    @Before
    fun setup() {
        store.currencies["USD"] = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true, createdAt = 1L)
        store.currencies["EUR"] = eur
    }

    private fun stored(code: String) = store.currencies.getValue(code)

    private fun choose(code: String) = viewModel.onCurrencyChosen(CurrencyCatalog.find(code)!!)

    private fun fillOwn(code: String = "pts", name: String = "Points", symbol: String = "pt", rate: String = "100") {
        viewModel.onCodeChanged(code)
        viewModel.onNameChanged(name)
        viewModel.onSymbolChanged(symbol)
        viewModel.onRateChanged(rate)
    }

    @Test
    fun `a new currency is chosen from the list and brings its name, symbol and decimals`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.isChoosing).isTrue()

        choose("KWD")
        assertThat(state.isChoosing).isFalse()
        assertThat(state.isEditMode).isFalse()
        assertThat(state.isOwn).isFalse()
        assertThat(state.name).isEqualTo("Kuwaiti Dinar")
        assertThat(state.decimals).isEqualTo(3)

        // Without a rate, which is allowed
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.isSaved).isTrue()
        val dinar = stored("KWD")
        assertThat(dinar.hasRate).isFalse()
        assertThat(dinar.decimals).isEqualTo(3)
        assertThat(dinar.isManualRate).isFalse()
        assertThat(dinar.onlineSince).isNull()
    }

    @Test
    fun `a rate can be fetched, and is an online rate from then on`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        choose("KWD")
        viewModel.fetchRate()
        advanceUntilIdle()

        assertThat(state.rate.text).isEqualTo("0.3071")
        assertThat(state.rate.fetchedAt).isNotNull()
        viewModel.save()
        advanceUntilIdle()

        val dinar = stored("KWD")
        assertThat(dinar.exchangeRateToDefault).isEqualTo(BigDecimal("0.3071"))
        assertThat(dinar.isManualRate).isFalse()
        assertThat(dinar.lastRateUpdate).isEqualTo(state.rate.fetchedAt)
    }

    @Test
    fun `without a connection the rate can still be typed`() = runTest(testDispatcher) {
        answer = CompletableDeferred(Result.failure(FileNotFoundException()))
        viewModel.start(null)
        advanceUntilIdle()
        choose("KWD")
        viewModel.fetchRate()
        advanceUntilIdle()
        assertThat(state.rate.error).isEqualTo(UiText.Resource(R.string.currency_rate_fetch_failed))
        assertThat(state.rate.isFetching).isFalse()

        viewModel.onRateChanged("0.3")
        assertThat(state.rate.error).isNull()
        viewModel.save()
        advanceUntilIdle()
        assertThat(stored("KWD").isManualRate).isTrue()
        assertThat(stored("KWD").onlineSince).isNull()
    }

    @Test
    fun `a rate typed while another is on its way is the one that counts`() = runTest(testDispatcher) {
        val rates = answer.await()
        answer = CompletableDeferred()
        viewModel.start(null)
        advanceUntilIdle()
        choose("KWD")
        viewModel.fetchRate()
        advanceUntilIdle()
        assertThat(state.rate.isFetching).isTrue()

        viewModel.onRateChanged("0.25")
        answer.complete(rates)
        advanceUntilIdle()
        assertThat(state.rate).isEqualTo(RateInput("0.25"))
        assertThat(state.isUpdatedOnline).isFalse()
    }

    @Test
    fun `a service that does not know the currency says so`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        choose("EGP")
        viewModel.fetchRate()
        advanceUntilIdle()
        assertThat(state.rate.error).isEqualTo(UiText.Resource(R.string.error_currency_no_online_rate))
    }

    @Test
    fun `one that is in the app already is opened to be changed`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        choose("EUR")
        assertThat(state.isEditMode).isTrue()
        assertThat(state.rate.text).isEqualTo("0.92")
        assertThat(state.rate.fetchedAt).isEqualTo(5L)

        viewModel.chooseAgain()
        assertThat(state.isChoosing).isTrue()
        choose("KWD")
        assertThat(state.isEditMode).isFalse()
        assertThat(state.rate).isEqualTo(RateInput())
    }

    @Test
    fun `every problem with a currency of one's own is shown next to its field`() = runTest(testDispatcher) {
        viewModel.start(null, isOwn = true)
        advanceUntilIdle()
        assertThat(state.isOwn).isTrue()
        fillOwn(code = "G1", name = " ", symbol = "", rate = "0")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.codeError).isEqualTo(UiText.Resource(R.string.error_currency_code))
        assertThat(state.nameError).isEqualTo(UiText.Resource(R.string.error_currency_name_required))
        assertThat(state.symbolError).isEqualTo(UiText.Resource(R.string.error_currency_symbol_required))
        assertThat(state.rate.error).isEqualTo(UiText.Resource(R.string.error_rate_not_positive))
        assertThat(store.currencies.keys).containsExactly("USD", "EUR")
    }

    @Test
    fun `a second rate is typed, put to use and taken away, and the first one stays as it is`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        assertThat(state.secondRate.text).isEmpty()
        viewModel.onSecondRateChanged("0.8")
        viewModel.onSecondRateUsed(true)
        viewModel.save()
        advanceUntilIdle()
        val changed = stored("EUR")
        assertThat(changed.secondRate).isEqualTo(BigDecimal("0.8"))
        assertThat(changed.usesSecondRate).isTrue()
        // Still an online rate, which updates replace
        assertThat(changed.exchangeRateToDefault).isEqualTo(eur.exchangeRateToDefault)
        assertThat(changed.onlineSince).isEqualTo(5L)
        assertThat(changed.isManualRate).isFalse()
    }

    @Test
    fun `without a second rate the switch means nothing`() = runTest(testDispatcher) {
        store.currencies["EUR"] = eur.copy(secondRate = BigDecimal("0.8"), usesSecondRate = true)
        viewModel.start("EUR")
        advanceUntilIdle()
        assertThat(state.secondRate.text).isEqualTo("0.8")
        assertThat(state.usesSecondRate).isTrue()
        viewModel.onSecondRateChanged("")
        viewModel.save()
        advanceUntilIdle()
        assertThat(stored("EUR").secondRate).isNull()
        assertThat(stored("EUR").usesSecondRate).isFalse()
    }

    @Test
    fun `a second rate the app has worked out keeps all its digits`() = runTest(testDispatcher) {
        val worked = BigDecimal("0.000011173184357541899441")
        store.currencies["EUR"] = eur.copy(secondRate = worked)
        viewModel.start("EUR")
        advanceUntilIdle()
        viewModel.onSymbolChanged("E")
        viewModel.save()
        advanceUntilIdle()
        assertThat(stored("EUR").secondRate).isEqualTo(worked)
    }

    /** The pound was made the default while its second rate, 90,000 for a dollar, was in use. The first one is 15,000. */
    private fun poundIsDefault() {
        store.currencies.clear()
        store.currencies["LBP"] = Currency(code = "LBP", name = "Pound", symbol = "L", isDefault = true, createdAt = 1L)
        store.currencies["USD"] = Currency(
            code = "USD", name = "US Dollar", symbol = "$", exchangeRateToDefault = BigDecimal.ONE.divide(BigDecimal(15_000), Currency.RATE_PRECISION),
            createdAt = 1L, lastRateUpdate = System.currentTimeMillis(), secondRate = BigDecimal.ONE.divide(BigDecimal(90_000), Currency.RATE_PRECISION),
            usesSecondRate = true
        )
    }

    @Test
    fun `a new currency whose online rate does not go with the others says so, and one tap puts it right`() = runTest(testDispatcher) {
        poundIsDefault()
        answer = CompletableDeferred(Result.success(mapOf("USD" to BigDecimal.ONE, "LBP" to BigDecimal(15_000), "GBP" to BigDecimal("0.75"))))
        viewModel.start(null)
        advanceUntilIdle()
        choose("GBP")
        assertThat(state.missingSecondRate).isNull()
        viewModel.fetchRate()
        advanceUntilIdle()
        val suggestion = state.missingSecondRate!!.suggestion!!

        viewModel.onSecondRateChanged(suggestion.toPlainString())
        // It is there, but does not count yet
        assertThat(state.missingSecondRate).isNotNull()
        viewModel.onSecondRateUsed(true)
        assertThat(state.missingSecondRate).isNull()
        viewModel.save()
        advanceUntilIdle()
        assertThat(stored("GBP").convert(BigDecimal("75"), stored("USD"))).isEqualTo(BigDecimal("100.00"))
        assertThat(stored("GBP").convert(BigDecimal("75"), stored("LBP"))).isEqualTo(BigDecimal("9000000.00"))
    }

    @Test
    fun `an existing one says so as well, but not about a rate the user types`() = runTest(testDispatcher) {
        poundIsDefault()
        store.currencies["EUR"] = eur.copy(exchangeRateToDefault = BigDecimal("0.00006"))
        viewModel.start("EUR")
        advanceUntilIdle()
        // Fetched on another day than that of the dollar
        assertThat(state.missingSecondRate).isEqualTo(MissingSecondRate(suggestion = null))
        viewModel.onRateChanged("0.00001")
        assertThat(state.missingSecondRate).isNull()
    }

    @Test
    fun `a second rate needs a first one, and both have to be rates`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        choose("KWD")
        viewModel.onSecondRateChanged("0.3")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.rate.error).isEqualTo(UiText.Resource(R.string.error_rate_required))

        viewModel.onRateChanged("0.31")
        viewModel.onSecondRateChanged("0")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.secondRate.error).isEqualTo(UiText.Resource(R.string.error_rate_not_positive))

        viewModel.onSecondRateChanged("0.3")
        viewModel.onSecondRateUsed(true)
        viewModel.save()
        advanceUntilIdle()
        assertThat(stored("KWD").rateInUse).isEqualTo(BigDecimal("0.3"))
    }

    @Test
    fun `tapping save twice adds one currency`() = runTest(testDispatcher) {
        viewModel.start(null, isOwn = true)
        advanceUntilIdle()
        fillOwn()
        viewModel.onDecimalsChanged(0)
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.isSaved).isTrue()
        val points = stored("PTS")
        assertThat(points.name).isEqualTo("Points")
        assertThat(points.decimals).isEqualTo(0)
        assertThat(points.exchangeRateToDefault).isEqualTo(BigDecimal("100"))
    }

    @Test
    fun `a code that is taken is refused, and a known one brings the rest`() = runTest(testDispatcher) {
        viewModel.start(null, isOwn = true)
        advanceUntilIdle()
        fillOwn(code = "EUR")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.codeError).isEqualTo(UiText.Resource(R.string.error_currency_exists))
        assertThat(state.isSaved).isFalse()

        viewModel.startOwn()
        viewModel.onCodeChanged("jpy")
        assertThat(state.name).isEqualTo("Japanese Yen")
        assertThat(state.symbol).isEqualTo("¥")
        assertThat(state.decimals).isEqualTo(0)
        // But nothing that somebody has typed is replaced
        viewModel.onNameChanged("Points")
        viewModel.onCodeChanged("KWD")
        assertThat(state.name).isEqualTo("Points")
    }

    @Test
    fun `another symbol or other decimals leave the rate and its date alone`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        viewModel.onSymbolChanged("EUR")
        viewModel.onDecimalsChanged(0)
        viewModel.save()
        advanceUntilIdle()

        val changed = stored("EUR")
        assertThat(changed).isEqualTo(eur.copy(symbol = "EUR", decimals = 0, updatedAt = changed.updatedAt))
    }

    @Test
    fun `the default currency keeps a rate of one`() = runTest(testDispatcher) {
        viewModel.start("USD")
        advanceUntilIdle()
        assertThat(state.isDefault).isTrue()
        viewModel.onRateChanged("5")
        viewModel.save()
        advanceUntilIdle()

        assertThat(stored("USD").exchangeRateToDefault).isEqualTo(BigDecimal.ONE)
        assertThat(stored("USD").isManualRate).isFalse()
    }

    @Test
    fun `typing a rate makes it the user's own, until they want it to be updated again`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        assertThat(state.isUpdatedOnline).isTrue()
        viewModel.onRateChanged("0.95")
        assertThat(state.isUpdatedOnline).isFalse()
        viewModel.onUpdatedOnlineChanged(true)
        viewModel.save()
        advanceUntilIdle()

        val changed = stored("EUR")
        assertThat(changed.isManualRate).isFalse()
        assertThat(changed.exchangeRateToDefault).isEqualTo(BigDecimal("0.95"))
        // It was typed, whatever becomes of it later
        assertThat(changed.onlineSince).isNull()
    }

    @Test
    fun `a rate can be replaced but not taken away`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        viewModel.onRateChanged("")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.rate.error).isEqualTo(UiText.Resource(R.string.error_rate_required))
        assertThat(stored("EUR")).isEqualTo(eur)
    }

    @Test
    fun `a rate that arrived while the form was open is kept`() = runTest(testDispatcher) {
        viewModel.start("EUR")
        advanceUntilIdle()
        store.currencies["EUR"] = eur.copy(exchangeRateToDefault = BigDecimal("0.81"), lastRateUpdate = 9L)
        viewModel.onSymbolChanged("EUR")
        viewModel.save()
        advanceUntilIdle()

        assertThat(stored("EUR").symbol).isEqualTo("EUR")
        assertThat(stored("EUR").exchangeRateToDefault).isEqualTo(BigDecimal("0.81"))
        assertThat(stored("EUR").lastRateUpdate).isEqualTo(9L)
    }

    @Test
    fun `the form tells when another currency has the same symbol`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        choose("CAD")
        assertThat(state.sharingSymbol).isEmpty()

        viewModel.onSymbolChanged("$")
        assertThat(state.sharingSymbol).containsExactly("USD")
        assertThat(state.preview.shownSymbol).isEqualTo("CA$")
    }

    @Test
    fun `the first currency of all becomes the default`() = runTest(testDispatcher) {
        store.currencies.clear()
        viewModel.start(null)
        advanceUntilIdle()
        choose("EGP")
        assertThat(state.defaultCode).isNull()
        viewModel.save()
        advanceUntilIdle()
        assertThat(stored("EGP").isDefault).isTrue()
    }

    @Test
    fun `a currency that was deleted meanwhile cannot be opened`() = runTest(testDispatcher) {
        viewModel.start("PTS")
        advanceUntilIdle()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_currency_not_found))
    }
}
