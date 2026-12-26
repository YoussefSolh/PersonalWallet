package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.home.LocalOpenOwner
import com.youssefsolh.personalwallet.domain.model.RecordOwner
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.presentation.alerts.AlertCount
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckActions
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckContent
import com.youssefsolh.personalwallet.presentation.home.FilterSheetContent
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.HomeUiState
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsContent
import com.youssefsolh.personalwallet.presentation.home.TransactionRow
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import org.junit.Test
import org.robolectric.annotation.Config

/** Home in all its states, the lists, and what opens from them. */
class HomePicturesTest : ScreenPictures() {

    // Home

    @Test
    fun home() = capture("home") { Home(HomeSamples.home) }

    @Test
    fun homeInArabic() = captureArabic("home") { Home(HomeSamples.home) }

    @Test
    fun homeInLargeText() = captureLargeText("home") { Home(HomeSamples.home) }

    /** A phone held sideways has little height, so the tabs are at the side. */
    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun homeInLandscape() = capture("home_landscape") { Home(HomeSamples.home) }

    @Test
    fun homeWithoutWallet() = capture("home_first_start") { Home(HomeSamples.homeWithoutWallet) }

    @Test
    fun homeNew() = capture("home_new") { Home(HomeSamples.homeNew) }

    /** Tall enough for everything Home can have to say. */
    @Test
    @Config(qualifiers = "+h1900dp")
    fun homeFull() = capture("home_full") { Home(HomeSamples.homeFull) }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun homeFullInArabic() = captureArabic("home_full") { Home(HomeSamples.homeFull) }

    @Test
    @Config(qualifiers = "+h3600dp")
    fun homeFullInLargeText() = captureLargeText("home_full") { Home(HomeSamples.homeFull) }

    @Test
    fun homeFailed() = capture("home_failed") {
        Home(HomeUiState(isLoading = false, error = uiText(R.string.dashboard_load_failed)))
    }

    // Lists

    @Test
    fun transactions() = capture("transactions") { Transactions(HomeSamples.transactionsTab) }

    @Test
    fun transactionsInArabic() = captureArabic("transactions") { Transactions(HomeSamples.transactionsTab) }

    @Test
    fun transactionsInLargeText() = captureLargeText("transactions") { Transactions(HomeSamples.transactionsTab) }

    /** The list behind a number: with a way back, and what it was narrowed to. */
    @Test
    fun transactionsFound() = capture("transactions_found") {
        TransactionsContent(
            state = HomeSamples.found,
            searchActions = SearchActions(),
            transactionActions = TransactionActions(),
            onAdd = null,
            onNavigateBack = {}
        )
    }

    /** The page of a budget: what was spent from it, and the way to its form. */
    @Test
    fun transactionsOfABudget() = capture("transactions_budget") {
        TransactionsContent(
            state = HomeSamples.found,
            searchActions = SearchActions(),
            transactionActions = TransactionActions(),
            onAdd = null,
            onNavigateBack = {},
            onEditBudget = {}
        )
    }

    @Test
    fun nothingFound() = capture("transactions_nothing_found") { Transactions(HomeSamples.nothingFound) }

    @Test
    fun filters() = capture("transactions_filters") {
        FilterSheetContent(state = HomeSamples.pickedDays, onFiltersChanged = {}, onDone = {}, offersWallets = true)
    }

    @Composable
    private fun CardFilter() = FilterSheetContent(state = HomeSamples.paidWithCard, onFiltersChanged = {}, onDone = {}, offersWallets = true)

    @Test
    fun cardFilter() = capture("transactions_filter_debit_card") { CardFilter() }

    @Test
    fun cardFilterInArabic() = captureArabic("transactions_filter_debit_card") { CardFilter() }

    @Test
    fun cardFilterLargeText() = captureLargeText("transactions_filter_debit_card") { CardFilter() }

    @Test
    fun paidWithCard() = capture("transactions_debit_card") { Transactions(HomeSamples.paidWithCard) }

    @Test
    fun walletDetail() = capture("wallet_detail") { WalletDetail() }

    @Test
    fun walletDetailInArabic() = captureArabic("wallet_detail") { WalletDetail() }

    // What opens from a transaction

    @Test
    fun transactionDetails() = capture("transaction_details") { Details("shop") }

    @Test
    fun splitDetails() = capture("transaction_details_split") { Details(SplitSamples.listed) }

    @Test
    fun splitDetailsInArabic() = captureArabic("transaction_details_split") { Details(SplitSamples.listed) }

    @Test
    fun splitInAList() = capture("transaction_row_split") {
        Column {
            TransactionRow(SplitSamples.listed, onClick = {})
            TransactionRow(SplitSamples.withoutDescription, onClick = {})
            TransactionRow(SplitSamples.partly, onClick = {})
        }
    }

    @Test
    fun transferDetails() = capture("transaction_details_transfer") { Details("rest") }

    @Test
    fun transferDetailsInArabic() = captureArabic("transaction_details_transfer") { Details("rest") }

    // Reports with a main category opened up

    @Test
    @Config(qualifiers = "+h1500dp")
    fun reports() = capture("reports_open_category") { Reports() }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun reportsInArabic() = captureArabic("reports_open_category") { Reports() }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun reportsInLargeText() = captureLargeText("reports_open_category") { Reports() }

    // The balance check

    @Test
    fun balanceCheck() = capture("balance_check") {
        BalanceCheckContent(state = HomeSamples.balanceCheck, actions = BalanceCheckActions(), onNavigateBack = {})
    }

    @Test
    fun balanceCheckInLargeText() = captureLargeText("balance_check") {
        BalanceCheckContent(state = HomeSamples.balanceCheck, actions = BalanceCheckActions(), onNavigateBack = {})
    }

    @Composable
    private fun Home(state: HomeUiState, alerts: AlertCount = if (state.isNew) AlertCount() else AlertCount(all = 4, new = 2)) = TabScreen(TopLevelTab.HOME) {
        HomeContent(state = state, actions = HomeActions(), transactionActions = TransactionActions(), alerts = alerts)
    }

    @Composable
    private fun Transactions(state: TransactionSearchState) = TabScreen(TopLevelTab.TRANSACTIONS) {
        TransactionsContent(
            state = state,
            searchActions = SearchActions(),
            transactionActions = TransactionActions(),
            onAdd = {},
            onNavigateBack = null,
            onExport = {}
        )
    }

    @Composable
    private fun Reports() = TabScreen(TopLevelTab.REPORTS) {
        ReportsContent(state = HomeSamples.reports, actions = ReportsActions())
    }

    @Composable
    private fun WalletDetail() = WalletDetailContent(
        state = HomeSamples.walletDetail,
        actions = WalletDetailActions(),
        searchActions = SearchActions(),
        transactionActions = TransactionActions(),
        onNavigateBack = {},
        onAddTransaction = {},
        onTransfer = {},
        onEditWallet = {}
    )

    /** Its interest looks like any other expense, but can only be changed from the loan. */
    @Test
    fun detailsOfALoan() = capture("details_loan") { InterestOfLoan() }

    @Test
    fun detailsOfALoanInArabic() = captureArabic("details_loan") { InterestOfLoan() }

    @Composable
    private fun InterestOfLoan() {
        val row = HomeSamples.list().rows.first { it.item.transaction.type == TransactionType.EXPENSE }
        val interest = row.copy(
            item = row.item.copy(transaction = row.item.transaction.copy(categoryId = DefaultCategories.LOANS, description = "Visa"), category = null),
            owner = RecordOwner.Loan("car")
        )
        CompositionLocalProvider(LocalOpenOwner provides {}) { Details(interest) }
    }

    @Composable
    private fun Details(id: String) = Details(HomeSamples.listed(id))

    @Composable
    private fun Details(row: ListedTransaction) = TransactionDetailsContent(
        row = row,
        onEdit = {},
        onRepeat = {},
        onDelete = {},
        onOpenDebts = {}
    )
}
