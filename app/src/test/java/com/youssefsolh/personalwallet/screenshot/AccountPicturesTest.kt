package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.accounts.AccountDetails
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardActions
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardContent
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardUiState
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import java.util.Locale
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Choosing the kind of a wallet, savings accounts with their interest, and debit cards. */
class AccountPicturesTest : ScreenPictures() {

    private fun page(wallet: Wallet, account: AccountDetails): @Composable () -> Unit = {
        WalletDetailContent(
            state = WalletDetailUiState(wallet = wallet, list = TransactionSearchState(isLoading = false)),
            actions = WalletDetailActions(),
            searchActions = SearchActions(),
            transactionActions = TransactionActions(),
            onNavigateBack = {},
            onAddTransaction = {},
            onTransfer = {},
            onEditWallet = {},
            account = account
        )
    }

    private fun form(state: AddWalletUiState): @Composable () -> Unit = {
        AddWalletContent(
            state = state, onNavigateBack = {}, onNameChanged = {}, onBalanceChanged = {}, onChooseCurrency = {}, onRateChanged = {},
            onFetchRate = {}, onInTotalChanged = {}, onSave = {}, onMessageShown = {}
        )
    }

    private fun card(state: DebitCardUiState): @Composable () -> Unit = {
        DebitCardContent(state, DebitCardActions(), onNavigateBack = {})
    }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun kinds() = capture("account_kinds", form(AccountSamples.kinds))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun kindsInArabic() = captureArabic("account_kinds", form(AccountSamples.kinds))

    @Test
    @Config(qualifiers = "+h1800dp")
    fun kindsWithLargeText() = captureLargeText("account_kinds", form(AccountSamples.kinds))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun savingsForm() = capture("account_savings_form", form(AccountSamples.savingsForm))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun savingsFormInArabic() = captureArabic("account_savings_form", form(AccountSamples.savingsForm))

    @Test
    @Config(qualifiers = "+h2300dp")
    fun savingsFormWithLargeText() = captureLargeText("account_savings_form", form(AccountSamples.savingsForm))

    /** Labels are longest in these languages, and with large text they take several lines. */
    private fun captureLargeTextIn(language: String, name: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("+$language")
        Locale.setDefault(Locale.forLanguageTag(language))
        captureLargeText("${name}_$language", content)
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun savingsFormWithLongLabels() = captureLargeTextIn("ru", "account_savings_form", form(AccountSamples.savingsForm))

    @Test
    @Config(qualifiers = "+h2600dp")
    fun cardWithDebtAndLongLabels() = captureLargeTextIn("fr", "account_card_debt", form(AccountSamples.cardWithDebt))

    @Test
    @Config(qualifiers = "+h2000dp")
    fun debitCardWithLongLabels() = captureLargeTextIn("ru", "debit_card", card(AccountSamples.debitCard))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun cardWithDebt() = capture("account_card_debt", form(AccountSamples.cardWithDebt))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun cardWithDebtInArabic() = captureArabic("account_card_debt", form(AccountSamples.cardWithDebt))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun interest() = capture("account_interest", page(AccountSamples.savings, AccountSamples.interest))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun interestInArabic() = captureArabic("account_interest", page(AccountSamples.savings, AccountSamples.interest))

    @Test
    @Config(qualifiers = "+h1600dp")
    fun interestWithLargeText() = captureLargeText("account_interest", page(AccountSamples.savings, AccountSamples.interest))

    @Test
    fun debitCards() = capture("account_debit_cards", page(AccountSamples.bank, AccountSamples.cards))

    @Test
    fun debitCardsInArabic() = captureArabic("account_debit_cards", page(AccountSamples.bank, AccountSamples.cards))

    @Test
    fun debitCard() = capture("debit_card", card(AccountSamples.debitCard))

    @Test
    fun debitCardInArabic() = captureArabic("debit_card", card(AccountSamples.debitCard))

    @Test
    @Config(qualifiers = "+h1500dp")
    fun debitCardWithLargeText() = captureLargeText("debit_card", card(AccountSamples.debitCard))

    @Test
    fun debitCardInsteadOfWallet() = capture("debit_card_instead", card(AccountSamples.insteadOfWallet))

    @Test
    fun debitCardWithoutAccount() = capture("debit_card_no_account", card(DebitCardUiState(isLoading = false)))

    @Test
    fun paidWithCard() = capture("debit_card_entry") {
        AddTransactionContent(
            state = AccountSamples.paidWithCard, actions = AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {}
        )
    }
}
