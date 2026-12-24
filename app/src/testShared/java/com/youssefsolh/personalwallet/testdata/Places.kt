package com.youssefsolh.personalwallet.testdata

import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.goals.GoalsViewModel
import com.youssefsolh.personalwallet.presentation.home.HomeViewModel
import com.youssefsolh.personalwallet.presentation.home.ListFilters
import com.youssefsolh.personalwallet.presentation.home.TransactionPeriod
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.home.TransactionsViewModel
import com.youssefsolh.personalwallet.presentation.left.LeftViewModel
import com.youssefsolh.personalwallet.presentation.planning.PlanningViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportsViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The places of the app that read much, for counting what they ask the database for and for timing them. Each is
 * a part of the app loaded the way its screen does it, until there is everything that the screen shows.
 *
 * The view models come from [activity], which has to be one that Hilt knows. Every visit gets new ones, as someone
 * does who has just opened the app. Has to be used on the main thread.
 */
class Places(private val activity: ComponentActivity, private val data: TenYears) {

    /** [name] is for people, and tells the places apart. */
    class Place(val name: String, internal val load: suspend Visit.() -> Unit)

    private val everydayAccount = data.wallets.first()
    private val travelCash = data.wallets.first { it.currency == "JPY" }

    /** Its parts load at the same time, and it shows when all are there. */
    val home = Place("Home") {
        coroutineScope {
            launch { model<LeftViewModel>().uiState.reaches { !it.isLoading }.also { check(it.loadError == null) } }
            model<HomeViewModel>().run {
                refresh()
                uiState.reaches { !it.isLoading }.also { check(it.error == null && it.latest.isNotEmpty()) }
            }
        }
    }

    val transactions = Place("Transactions") { list() }

    /** Someone who scrolls down to the entries of half a year ago. */
    val moreTransactions = Place("Transactions, the fifth page") {
        list {
            repeat(4) { page ->
                actions.onLoadMore()
                uiState.reaches { it.rows.count() > (page + 1) * 200 }
            }
        }
    }

    val searchOften = Place("Search for a frequent word") { search(TenYears.OFTEN) }
    val searchRare = Place("Search for something rare") { search("no. 49") }
    val searchNothing = Place("Search without a result") { search("Кофе без сахара") }

    val filterCategory = Place("Filter: a category") {
        filter(ListFilters(categoryId = data.categories.first().id))
    }
    val filterMuch = Place("Filter: expenses of this year from one wallet") {
        filter(ListFilters(type = TransactionType.EXPENSE, period = TransactionPeriod.THIS_YEAR, walletId = everydayAccount.id))
    }

    val busyWallet = Place("Wallet with many entries") { wallet(everydayAccount.id) }
    val quietWallet = Place("Wallet with few entries") { wallet(travelCash.id) }

    val reportOfMonth = Place("Report of a month") { model<ReportsViewModel>().run { refresh() }.also { report() } }
    val reportOfYear = Place("Report of a year") { model<ReportsViewModel>().run { onPeriodSelected(ReportPeriod.YEAR) }.also { report() } }
    val reportOfAllTime = Place("Report of all time") {
        model<ReportsViewModel>().run {
            onCustomRangeSelected(PickerDates.toPickerMillis(data.transactions.first().timestamp), PickerDates.toPickerMillis(data.now))
        }
        report()
    }

    val planning = Place("Planning") {
        model<PlanningViewModel>().refresh()
        model<GoalsViewModel>().refresh()
        model<PlanningViewModel>().uiState.reaches { !it.budgets.isLoading && !it.bills.isLoading && !it.debts.isLoading }
            .also { check(it.budgets.items.isNotEmpty() && it.debts.items.isNotEmpty()) }
        model<GoalsViewModel>().uiState.reaches { !it.isLoading }.also { check(it.overview.open.size == 2) }
    }

    val debts = Place("Debts") {
        model<PersonDebtsViewModel>().uiState.reaches { !it.isLoading }.also { check(it.open.isNotEmpty()) }
    }

    val form = Place("Form for an entry") { form() }

    /** The first letter reads the history; it is there for the next ones. */
    val typing = Place("Suggestions for the first letter") {
        form()
        model<AddTransactionViewModel>().run {
            onDescriptionChanged("c")
            uiState.reaches { it.matches.isNotEmpty() }
        }
    }

    val all = listOf(
        home, transactions, moreTransactions, searchOften, searchRare, searchNothing, filterCategory, filterMuch, busyWallet, quietWallet,
        reportOfMonth, reportOfYear, reportOfAllTime, planning, debts, form, typing
    )

    /** Returns when the place has everything it shows. */
    suspend fun visit(place: Place) {
        val visit = Visit()
        try {
            place.load(visit)
        } finally {
            visit.leave()
        }
    }

    private var visits = 0

    inner class Visit {
        private val store = ViewModelStore()
        // Hilt keeps the saved state of a view model in the activity, under this key
        private val number = visits++

        @PublishedApi
        internal fun <T : ViewModel> model(type: Class<T>): T = ViewModelProvider.create(
            store, activity.defaultViewModelProviderFactory, activity.defaultViewModelCreationExtras
        )["$number ${type.name}", type.kotlin]

        inline fun <reified T : ViewModel> model(): T = model(T::class.java)

        fun leave() = store.clear()
    }

    private suspend fun Visit.list(then: suspend TransactionsViewModel.() -> Unit = {}) = model<TransactionsViewModel>().run {
        start(ListFilters())
        uiState.reaches { !it.isLoading }.also { it.checkFound() }
        then()
    }

    private suspend fun Visit.search(text: String) = list {
        actions.onTextChanged(text)
        uiState.reaches { it.sums != null }
    }

    private suspend fun Visit.filter(filters: ListFilters) = model<TransactionsViewModel>().run {
        start(filters)
        uiState.reaches { !it.isLoading }.also { it.checkFound() }
    }

    private suspend fun Visit.wallet(id: String) = model<WalletDetailViewModel>().run {
        loadWallet(id)
        uiState.reaches { it.wallet != null && !it.list.isLoading }.list.checkFound()
    }

    private suspend fun Visit.report() = model<ReportsViewModel>().uiState.reaches { !it.isLoading }
        .also { check(it.error == null && it.report?.isEmpty == false && it.previous != null || it.period == ReportPeriod.CUSTOM) }

    private suspend fun Visit.form() = model<AddTransactionViewModel>().run {
        start()
        uiState.reaches { it.areWalletsLoaded && it.categories.isNotEmpty() }
    }

    private fun TransactionSearchState.checkFound() = check(error == null && days.isNotEmpty())

    private suspend fun <T> Flow<T>.reaches(condition: (T) -> Boolean): T = first(condition)
}
