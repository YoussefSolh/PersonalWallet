package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.CurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RateInput
import java.math.BigDecimal
import org.junit.Test

/** A currency with two rates: its form, the list of currencies, and a transfer that offers both. */
class SecondRatePicturesTest : ScreenPictures() {

    private val pounds = Currency(
        code = "EGP", name = "Egyptian Pound", symbol = "E£", exchangeRateToDefault = BigDecimal("30.9"), createdAt = SampleData.NOW - 1,
        lastRateUpdate = SampleData.NOW, secondRate = BigDecimal("47.5"), usesSecondRate = true
    )

    @Composable
    private fun CurrencyForm() = AddCurrencyContent(
        state = AddCurrencyUiState(
            inApp = listOf(SampleData.usd, pounds), isEditMode = true, code = pounds.code, name = pounds.name, symbol = pounds.symbol,
            rate = RateInput("30.9"), secondRate = RateInput("47.5"), usesSecondRate = true, isLoading = false
        ),
        actions = AddCurrencyActions(),
        onNavigateBack = {}
    )

    @Test
    fun form() = capture("second_rate_form") { CurrencyForm() }

    @Test
    fun formInArabic() = captureArabic("second_rate_form") { CurrencyForm() }

    @Test
    fun formInLargeText() = captureLargeText("second_rate_form") { CurrencyForm() }

    @Composable
    private fun List() = ManageCurrenciesContent(
        state = CurrencyUiState(currencies = listOf(SampleData.usd, pounds, SampleData.eur), isLoading = false),
        onNavigateBack = {}, onAdd = {}, onEdit = {}, onMakeDefault = {}, onDelete = {}, onAutoRatesChanged = {}, onUpdateRates = {},
        onRetry = {}, onMessageShown = {}
    )

    @Test
    fun list() = capture("second_rate_list") { List() }

    @Test
    fun listInArabic() = captureArabic("second_rate_list") { List() }

    @Composable
    private fun Transfer() = AddTransactionContent(
        state = EntrySampleData.transferBetweenCurrencies.let { state ->
            state.copy(currencies = state.currencies.map { if (it.code == "EUR") it.copy(secondRate = BigDecimal("0.8")) else it })
        },
        actions = AddTransactionActions(),
        onNavigateBack = {},
        onNavigateToAddCategory = {}
    )

    @Test
    fun transfer() = capture("second_rate_transfer") { Transfer() }

    @Test
    fun transferInArabic() = captureArabic("second_rate_transfer") { Transfer() }

    @Test
    fun transferInLargeText() = captureLargeText("second_rate_transfer") { Transfer() }
}
