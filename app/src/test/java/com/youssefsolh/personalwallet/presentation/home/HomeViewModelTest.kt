package com.youssefsolh.personalwallet.presentation.home

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetMonthSpendingUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTightBudgetsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetUpcomingUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.UpcomingEntry
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.finish
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/** What Home tells, and what it leaves out because there is nothing to tell. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk {
        coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList())
    }
    private val getPeriods = GetPeriodsUseCase(FakePeriodSettings())
    private val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
    private val getTightBudgets: GetTightBudgetsUseCase = mockk()
    private val getUpcoming: GetUpcomingUseCase = mockk()

    private val previousZone = TimeZone.getDefault()
    private var now = at(Calendar.MARCH, 15)

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addCurrency("XXX", "0")
        coEvery { getTightBudgets(any()) } returns Result.success(budgets(0))
        every { getUpcoming.observe(any(), any()) } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(previousZone)
    }

    private fun home(
        vararg notices: HomeNoticeSource,
        wallets: WalletRepository = store.walletRepository,
        background: CoroutineDispatcher = dispatcher,
        firstContent: FirstContent = FirstContent()
    ) = HomeViewModel(
        GetAllWalletsUseCase(wallets),
        store.currencyRepository,
        ListTransactionsUseCase(store.transactionRepository, categories, wallets, store.currencyRepository, photosOf(), store.personDebtRepository),
        GetMonthSpendingUseCase(getPeriods, amounts, GetReportComparisonUseCase(amounts, getPeriods)),
        getTightBudgets,
        getUpcoming,
        notices.toSet(),
        background,
        firstContent
    ).apply { now = { this@HomeViewModelTest.now } }

    /** What Home shows once it has been opened. */
    private fun shown(viewModel: HomeViewModel = home()): HomeUiState {
        viewModel.refresh()
        idle()
        return viewModel.uiState.value
    }

    private fun idle() = dispatcher.scheduler.advanceUntilIdle()

    private fun at(month: Int, day: Int, hour: Int = 12): Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(2026, month, day, hour, 0)
    }.timeInMillis

    private fun wallet(id: String, balance: String, change: (Wallet) -> Wallet = { it }, currency: String = "USD") {
        store.addWallet(id, balance, currency)
        store.wallets[id] = change(store.wallets.getValue(id))
    }

    private fun spend(id: String, amount: String, time: Long = now, wallet: String = "cash") {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = id, categoryId = "food",
            fromWalletId = wallet, toWalletId = null, timestamp = time
        )
    }

    private fun budgets(count: Int): GetBudgetStatusUseCase.Budgets = mockk {
        every { budgets } returns List(count) { index -> mockk { every { budget.id } returns "b$index" } }
    }

    private fun source(notice: HomeNotice?) = object : HomeNoticeSource {
        val current = MutableStateFlow(notice)
        override fun observe(): Flow<HomeNotice?> = current
        override suspend fun onDismissed() {
            current.value = null
        }
    }

    private fun notice(importance: HomeNotice.Importance) =
        HomeNotice(importance, UiText.Plain(importance.name), UiText.Plain(""), UiText.Plain(""), BackupRoute)

    // How much there is

    /** By then the screen is still being built. When it is there, nothing has to be read twice. */
    @Test
    fun `everything is read as soon as somebody opens Home, and again when they come back`() {
        val asked = mutableListOf<Long>()
        coEvery { getTightBudgets(any()) } answers {
            asked += firstArg<Long>()
            Result.success(budgets(0))
        }
        val viewModel = home()
        idle()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        viewModel.refresh()
        idle()
        assertThat(asked).containsExactly(now)

        val before = now
        now = at(Calendar.MARCH, 16)
        viewModel.refresh()
        idle()
        assertThat(asked).containsExactly(before, now).inOrder()
    }

    @Test
    fun `the total adds up all wallets, also those below zero and in other currencies`() {
        wallet("cash", "10.00")
        wallet("card", "-4.50")
        wallet("trip", "8.00", currency = "EUR") // 16 USD

        val state = shown()

        assertThat(state.total.amount.compareTo(BigDecimal("21.50"))).isEqualTo(0)
        assertThat(state.isTotalConverted).isTrue()
        assertThat(state.currencyCode).isEqualTo("USD")
        assertThat(state.wallets.map { it.id }).containsExactly("cash", "card", "trip").inOrder()
        assertThat(state.isLoading).isFalse()
    }

    @Test
    fun `savings goals are in the total, but not among the wallets`() {
        wallet("cash", "10.00")
        wallet("holiday", "90.00", change = { it.copy(kind = WalletKind.SAVINGS) })

        val state = shown()

        assertThat(state.total.amount.compareTo(BigDecimal("100"))).isEqualTo(0)
        assertThat(state.total.putAside.compareTo(BigDecimal("90"))).isEqualTo(0)
        assertThat(state.wallets.map { it.id }).containsExactly("cash")
        assertThat(state.isTotalConverted).isFalse()
    }

    @Test
    fun `wallets that are not in the total are named`() {
        wallet("cash", "10.00")
        wallet("odd", "5.00", currency = "XXX")
        wallet("shop", "70.00", change = { it.copy(isInTotal = false) })

        val state = shown()

        assertThat(state.total.amount.compareTo(BigDecimal("10"))).isEqualTo(0)
        assertThat(state.total.leftOut.map { it.id }).containsExactly("odd")
        assertThat(state.total.notCounted.map { it.id }).containsExactly("shop")
        assertThat(state.wallets).hasSize(3)
    }

    // What was spent and written down

    @Test
    fun `this month is compared with the same days of the last one`() {
        wallet("cash", "0")
        spend("rent", "100", at(Calendar.MARCH, 1))
        spend("rent before", "80", at(Calendar.FEBRUARY, 15, hour = 23))
        spend("later in February", "500", at(Calendar.FEBRUARY, 16))

        val spending = shown().spending

        assertThat(spending?.spent).isEqualTo(BigDecimal("100.00"))
        assertThat(spending?.spentBefore).isEqualTo(BigDecimal("80.00"))
    }

    @Test
    fun `the five latest transactions are there, the newest first`() {
        wallet("cash", "0")
        (1..7).forEach { spend("t$it", "1", at(Calendar.MARCH, it)) }

        val state = shown()

        assertThat(state.latest.map { it.id }).containsExactly("t7", "t6", "t5", "t4", "t3").inOrder()
        assertThat(state.isNew).isFalse()
        assertThat(state.today).isEqualTo(now)
    }

    @Test
    fun `someone who has just begun has nothing of all this`() {
        wallet("cash", "0")

        val state = shown()

        assertThat(state.isNew).isTrue()
        assertThat(state.spending).isNull()
        assertThat(state.budgets).isEmpty()
        assertThat(state.upcoming).isEmpty()
        assertThat(state.wallets).hasSize(1)
    }

    // What needs a look

    @Test
    fun `at most three budgets are shown, the tightest ones`() {
        wallet("cash", "0")
        coEvery { getTightBudgets(any()) } returns Result.success(budgets(5))

        assertThat(shown().budgets.map { it.budget.id }).containsExactly("b0", "b1", "b2").inOrder()
    }

    @Test
    fun `what is due is passed on as it is`() {
        wallet("cash", "0")
        val rent: UpcomingEntry = mockk()
        every { getUpcoming.observe(any(), any()) } returns flowOf(listOf(rent))

        assertThat(shown().upcoming).containsExactly(rent)
    }

    @Test
    fun `a part that fails does not take the others with it`() {
        wallet("cash", "10.00")
        spend("lunch", "3")
        coEvery { getTightBudgets(any()) } returns Result.failure(IllegalStateException("budgets"))
        every { getUpcoming.observe(any(), any()) } returns flow { throw IllegalStateException("rules") }

        val state = shown()

        assertThat(state.error).isNull()
        assertThat(state.budgets).isEmpty()
        assertThat(state.upcoming).isEmpty()
        assertThat(state.latest).hasSize(1)
        assertThat(state.spending?.spent).isEqualTo(BigDecimal("3.00"))
    }

    // Coming back, and failures

    @Test
    fun `coming back shows what has changed, and a new month begins at nothing`() {
        wallet("cash", "10.00")
        spend("rent", "100", at(Calendar.MARCH, 1))
        spend("lunch", "3")
        val viewModel = home()
        assertThat(shown(viewModel).spending?.spent).isEqualTo(BigDecimal("103.00"))

        now = at(Calendar.APRIL, 1)
        wallet("bank", "5.00")
        val state = shown(viewModel)

        assertThat(state.wallets).hasSize(2)
        assertThat(state.spending?.spent).isEqualTo(BigDecimal("0.00"))
        assertThat(state.spending?.spentBefore).isEqualTo(BigDecimal("100.00"))
        assertThat(state.today).isEqualTo(now)
    }

    @Test
    fun `a failed load is told in plain words and can be tried again`() {
        val failing: WalletRepository = mockk()
        coEvery { failing.getAllWallets() } throws IllegalStateException("database is locked")
        val viewModel = home(wallets = failing)

        // The exception's own text is never shown
        assertThat(shown(viewModel).error).isEqualTo(UiText.Resource(R.string.dashboard_load_failed))
        assertThat(viewModel.uiState.value.isLoading).isFalse()

        coEvery { failing.getAllWallets() } returns flowOf(listOf(Wallet(id = "cash", name = "Cash", balance = BigDecimal.TEN)))
        viewModel.retry()
        idle()
        assertThat(viewModel.uiState.value.error).isNull()
        assertThat(viewModel.uiState.value.wallets).hasSize(1)
    }

    @Test
    fun `work that can wait begins when everything is there`() {
        val firstContent = FirstContent()
        var hasBegun = false
        CoroutineScope(dispatcher).launch {
            firstContent.await()
            hasBegun = true
        }
        dispatcher.scheduler.advanceTimeBy(2_000)
        assertThat(hasBegun).isFalse()

        val viewModel = home(firstContent = firstContent)
        dispatcher.scheduler.runCurrent()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        dispatcher.scheduler.advanceTimeBy(1_000)
        assertThat(hasBegun).isTrue()
    }

    @Test
    fun `everything is added up away from the main thread`() {
        // Whatever runs on the main dispatcher stays on the thread of the test
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val threads = CopyOnWriteArraySet<String>()
        val wallet = Wallet(id = "cash", name = "Cash", balance = BigDecimal("12.50"), currency = "USD")
        val watched: WalletRepository = mockk()
        coEvery { watched.getAllWallets() } returns flow {
            // With coroutine debugging on, the name of the coroutine is added to that of the thread
            threads += Thread.currentThread().name.substringBefore(" @")
            emit(listOf(wallet))
        }

        Executors.newSingleThreadExecutor { Thread(it, "calculator") }.asCoroutineDispatcher().use { calculator ->
            val viewModel = home(wallets = watched, background = calculator)
            viewModel.refresh()
            val state = runBlocking { withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } } }
            assertThat(state.total.amount).isEqualTo(BigDecimal("12.50"))
            viewModel.finish()
        }
        assertThat(threads).containsExactly("calculator")
    }

    // Notices

    @Test
    fun `one notice at a time, the most important first`() {
        val hint = source(notice(HomeNotice.Importance.HINT))
        val risk = source(notice(HomeNotice.Importance.DATA_AT_RISK))
        val viewModel = home(hint, source(null), risk)
        idle()
        assertThat(viewModel.uiState.value.notice?.importance).isEqualTo(HomeNotice.Importance.DATA_AT_RISK)

        viewModel.dismissNotice()
        idle()
        assertThat(risk.current.value).isNull()
        assertThat(viewModel.uiState.value.notice?.importance).isEqualTo(HomeNotice.Importance.HINT)

        viewModel.dismissNotice()
        idle()
        assertThat(viewModel.uiState.value.notice).isNull()
        // Nothing left to close
        viewModel.dismissNotice()
    }

    @Test
    fun `notices are worked out and closed away from the main thread`() {
        // As above: whatever runs on the main dispatcher stays on the thread of the test
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val threads = CopyOnWriteArraySet<String>()
        val isClosed = CompletableDeferred<Unit>()
        val source = object : HomeNoticeSource {
            override fun observe(): Flow<HomeNotice?> = flow {
                threads += Thread.currentThread().name.substringBefore(" @")
                emit(notice(HomeNotice.Importance.HINT))
            }
            override suspend fun onDismissed() {
                threads += Thread.currentThread().name.substringBefore(" @")
                isClosed.complete(Unit)
            }
        }

        Executors.newSingleThreadExecutor { Thread(it, "calculator") }.asCoroutineDispatcher().use { calculator ->
            val viewModel = home(source, background = calculator)
            runBlocking {
                withTimeout(5_000) {
                    viewModel.uiState.first { it.notice != null }
                    viewModel.dismissNotice()
                    isClosed.await()
                }
            }
            viewModel.finish()
        }
        assertThat(threads).containsExactly("calculator")
    }

    @Test
    fun `an app that was left open asks for the notices of the new day`() {
        wallet("cash", "0")
        val due = at(Calendar.MARCH, 16)
        val bill = object : HomeNoticeSource {
            override fun observe(): Flow<HomeNotice?> = flow { emit(if (now >= due) notice(HomeNotice.Importance.DUE) else null) }
            override suspend fun onDismissed() = Unit
        }
        val viewModel = home(bill)
        shown(viewModel)
        assertThat(shown(viewModel).notice).isNull()
        now = due
        assertThat(shown(viewModel).notice).isNotNull()
    }

    @Test
    fun `a notice stays while the rest is read again`() {
        wallet("cash", "0")
        val viewModel = home(source(notice(HomeNotice.Importance.DUE)))
        idle()
        assertThat(shown(viewModel).notice).isNotNull()
        assertThat(shown(viewModel).notice).isNotNull()
    }

    @Test
    fun `a source that fails or never answers does not silence the others`() {
        val failing = object : HomeNoticeSource {
            override fun observe(): Flow<HomeNotice?> = flow { throw IllegalStateException("disk") }
            override suspend fun onDismissed() = Unit
        }
        val silent = object : HomeNoticeSource {
            override fun observe(): Flow<HomeNotice?> = flow { awaitCancellation() }
            override suspend fun onDismissed() = Unit
        }
        val viewModel = home(failing, silent, source(notice(HomeNotice.Importance.DUE)))
        idle()
        assertThat(viewModel.uiState.value.notice?.importance).isEqualTo(HomeNotice.Importance.DUE)
    }
}
