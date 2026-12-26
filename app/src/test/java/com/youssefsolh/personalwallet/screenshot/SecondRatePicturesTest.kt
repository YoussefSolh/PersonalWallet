package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MissingSecondRate
import com.youssefsolh.personalwallet.presentation.accounts.AccountForm
import com.youssefsolh.personalwallet.presentation.rates.SecondRateSection
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.CurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.NewCurrency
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

    // The pound is the default, and a dollar costs more than online rates say

    private val poundAsDefault = pounds.copy(exchangeRateToDefault = BigDecimal.ONE, isDefault = true, secondRate = null, usesSecondRate = false)
    private val dollarInPounds = SampleData.usd.copy(
        exchangeRateToDefault = BigDecimal("0.0323625"), isDefault = false, createdAt = SampleData.NOW - 1, lastRateUpdate = SampleData.NOW,
        secondRate = BigDecimal("0.021052631578947368421"), usesSecondRate = true
    )

    @Composable
    private fun NewCurrencyForm(fetchedAt: Long = SampleData.NOW) = AddCurrencyContent(
        state = AddCurrencyUiState(
            inApp = listOf(poundAsDefault, dollarInPounds), code = "EUR", name = "Euro", symbol = "€",
            rate = RateInput("0.0297735", fetchedAt = fetchedAt), isLoading = false
        ),
        actions = AddCurrencyActions(),
        onNavigateBack = {}
    )

    @Test
    fun missing() = capture("second_rate_missing") { NewCurrencyForm() }

    @Test
    fun missingInArabic() = captureArabic("second_rate_missing") { NewCurrencyForm() }

    @Test
    fun missingInLargeText() = captureLargeText("second_rate_missing") {
        // Alone, because in the form it is further down than a picture reaches
        Column(Modifier.padding(16.dp)) {
            SecondRateSection(
                rate = RateInput(), isUsed = false, code = "EUR", defaultCode = "EGP", onRateChanged = {}, onUsedChanged = {},
                missing = MissingSecondRate(BigDecimal("0.0193684"))
            )
        }
    }

    @Test
    fun missingAndUnknown() = capture("second_rate_missing_unknown") { NewCurrencyForm(fetchedAt = SampleData.NOW - 3 * LocalDays.DAY_MILLIS) }

    @Composable
    private fun ListWithHint() = ManageCurrenciesContent(
        state = CurrencyUiState(
            currencies = listOf(
                poundAsDefault, dollarInPounds,
                SampleData.eur.copy(exchangeRateToDefault = BigDecimal("0.0297735"), createdAt = SampleData.NOW - 1, lastRateUpdate = SampleData.NOW, isManualRate = false)
            ),
            isLoading = false
        ),
        onNavigateBack = {}, onAdd = {}, onEdit = {}, onMakeDefault = {}, onDelete = {}, onAutoRatesChanged = {}, onUpdateRates = {},
        onRetry = {}, onMessageShown = {}
    )

    @Test
    fun missingInList() = capture("second_rate_missing_list") { ListWithHint() }

    @Test
    fun missingInListInArabic() = captureArabic("second_rate_missing_list") { ListWithHint() }

    @Test
    fun missingInWallet() = capture("second_rate_missing_wallet") {
        AddWalletContent(
            state = AddWalletUiState(
                name = "Paris", account = AccountForm(AccountType.CASH), currencyCode = "EUR", currencies = listOf(poundAsDefault, dollarInPounds),
                newCurrency = NewCurrency(checkNotNull(CurrencyCatalog.find("EUR")), RateInput("0.0297735", fetchedAt = SampleData.NOW))
            ),
            onNavigateBack = {}, onNameChanged = {}, onBalanceChanged = {}, onChooseCurrency = {}, onRateChanged = {}, onFetchRate = {},
            onInTotalChanged = {}, onSave = {}, onMessageShown = {}
        )
    }
}
