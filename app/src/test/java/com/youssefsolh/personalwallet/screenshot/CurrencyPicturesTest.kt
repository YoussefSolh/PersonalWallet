package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.presentation.accounts.AccountForm
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencyList
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.NewCurrency
import com.youssefsolh.personalwallet.presentation.viewmodel.RateInput
import org.junit.Test

/** The list of all currencies, and the forms in which one gets its rate, its symbol and its decimals. */
class CurrencyPicturesTest : ScreenPictures() {

    private val inApp = listOf(SampleData.usd, SampleData.eur)

    @Composable
    private fun List(query: String) = CurrencyList(
        query = query,
        onQueryChanged = {},
        currencies = CurrencyCatalog.all(),
        selectedCode = "USD",
        onSelected = {},
        inApp = inApp.map { CurrencyCatalog.describe(it) },
        nearby = listOf("EGP"),
        onAddOwn = {},
        modifier = Modifier.fillMaxSize()
    )

    @Test
    fun list() = capture("currency_list") { List("") }

    @Test
    fun listInArabic() = captureArabic("currency_list") { List("") }

    @Test
    fun listInLargeText() = captureLargeText("currency_list") { List("") }

    /** Found by the name, by the symbol and by a country. */
    @Test
    fun search() = capture("currency_list_search") { List("fr") }

    @Test
    fun nothingFound() = capture("currency_list_empty") { List("qwxz") }

    /** A wallet in a currency that the app does not have yet, whose rate was fetched just now. */
    @Composable
    private fun WalletForm() {
        val dinar = checkNotNull(CurrencyCatalog.find("KWD"))
        AddWalletContent(
            state = AddWalletUiState(
                name = "Kuwait",
                balance = "1250.5",
                currencyCode = "KWD",
                currencies = inApp,
                account = AccountForm(AccountType.CASH),
                newCurrency = NewCurrency(dinar, RateInput("0.3071", fetchedAt = SampleData.NOW))
            ),
            onNavigateBack = {},
            onNameChanged = {},
            onBalanceChanged = {},
            onChooseCurrency = {},
            onRateChanged = {},
            onFetchRate = {},
            onInTotalChanged = {},
            onSave = {},
            onMessageShown = {}
        )
    }

    @Test
    fun walletInNewCurrency() = capture("add_wallet_new_currency") { WalletForm() }

    @Test
    fun walletInNewCurrencyInArabic() = captureArabic("add_wallet_new_currency") { WalletForm() }

    @Test
    fun walletInNewCurrencyInLargeText() = captureLargeText("add_wallet_new_currency") { WalletForm() }

    /** A known currency whose symbol another one has as well. */
    @Test
    fun editCurrency() = capture("edit_currency") {
        AddCurrencyContent(
            state = AddCurrencyUiState(
                inApp = inApp + SampleData.eur.copy(code = "CAD"),
                isEditMode = true,
                code = "CAD",
                name = "Canadian Dollar",
                symbol = "$",
                rate = RateInput("1.37", fetchedAt = SampleData.NOW),
                isLoading = false
            ),
            actions = AddCurrencyActions(),
            onNavigateBack = {}
        )
    }
}
