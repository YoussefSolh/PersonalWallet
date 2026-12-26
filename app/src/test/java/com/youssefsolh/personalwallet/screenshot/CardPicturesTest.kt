package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.usecase.CardOverview
import com.youssefsolh.personalwallet.presentation.alerts.CardPlanUiState
import com.youssefsolh.personalwallet.presentation.alerts.CardRemindersLineContent
import com.youssefsolh.personalwallet.presentation.cards.PayCardActions
import com.youssefsolh.personalwallet.presentation.cards.PayCardContent
import com.youssefsolh.personalwallet.presentation.cards.PayCardUiState
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.left.LeftActions
import com.youssefsolh.personalwallet.presentation.left.LeftContent
import com.youssefsolh.personalwallet.presentation.left.LeftUiState
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** Credit cards: their page, their form, paying them, and buying in instalments. */
class CardPicturesTest : ScreenPictures() {

    private fun page(card: CardOverview): @Composable () -> Unit = {
        WalletDetailContent(
            state = WalletDetailUiState(wallet = card.card, list = TransactionSearchState(isLoading = false)),
            actions = WalletDetailActions(),
            searchActions = SearchActions(),
            transactionActions = TransactionActions(),
            onNavigateBack = {},
            onAddTransaction = {},
            onTransfer = {},
            onEditWallet = {},
            card = card,
            cardReminders = { CardRemindersLineContent(CardPlanUiState(CardReminderPlan(), card.card), onOpen = {}, onAllow = {}) }
        )
    }

    private fun pay(state: PayCardUiState): @Composable () -> Unit = {
        PayCardContent(state = state, actions = PayCardActions(), onNavigateBack = {}, onAddWallet = {})
    }

    @Composable
    private fun Form() = AddWalletContent(
        state = CardSamples.form, onNavigateBack = {}, onNameChanged = {}, onBalanceChanged = {}, onChooseCurrency = {}, onRateChanged = {},
        onFetchRate = {}, onInTotalChanged = {}, onSave = {}, onMessageShown = {}
    )

    @Composable
    private fun Entry(state: AddTransactionUiState = CardSamples.instalments) = AddTransactionContent(
        state = state, actions = AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {}
    )

    @Test
    @Config(qualifiers = "+h1000dp")
    fun card() = capture("card", page(CardSamples.open))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun cardInArabic() = captureArabic("card", page(CardSamples.open))

    @Test
    @Config(qualifiers = "+h1800dp")
    fun cardWithLargeText() = captureLargeText("card", page(CardSamples.open))

    @Test
    fun overdue() = capture("card_overdue", page(CardSamples.overdue))

    @Test
    fun withCredit() = capture("card_credit", page(CardSamples.withCredit))

    @Test
    fun withoutDays() = capture("card_without_days", page(CardSamples.withoutDays))

    @Test
    fun pay() = capture("card_pay", pay(CardSamples.pay))

    @Test
    fun payInArabic() = captureArabic("card_pay", pay(CardSamples.pay))

    @Test
    @Config(qualifiers = "+h1200dp")
    fun payWithLargeText() = captureLargeText("card_pay", pay(CardSamples.pay))

    @Test
    fun payFromAnotherCurrency() = capture("card_pay_euros", pay(CardSamples.payFromEuros))

    @Test
    @Config(qualifiers = "+h1100dp")
    fun form() = capture("card_form") { Form() }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun formInArabic() = captureArabic("card_form") { Form() }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun formWithLargeText() = captureLargeText("card_form") { Form() }

    @Test
    fun instalments() = capture("card_instalments") { Entry() }

    @Test
    fun split() = capture("card_split") { Entry(CardSamples.split) }

    @Test
    fun instalmentsInArabic() = captureArabic("card_instalments") { Entry() }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun instalmentsWithLargeText() = captureLargeText("card_instalments") { Entry() }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun left() = capture("card_left") { LeftContent(LeftUiState(LeftSamples.withCards), LeftActions(), onNavigateBack = {}) }

    @Test
    fun purchase() = capture("card_purchase") {
        EditRecurringContent(
            state = EditRecurringUiState(
                isEditMode = true, amount = "83.33", description = "Laptop", categoryId = "expense_shopping", walletId = "card",
                nextDate = CardSamples.purchase.nextDate, instalments = CardSamples.purchase, wallets = SampleData.wallets + CardSamples.open.card,
                isLoading = false
            ),
            actions = EditRecurringActions(),
            onNavigateBack = {}
        )
    }
}
