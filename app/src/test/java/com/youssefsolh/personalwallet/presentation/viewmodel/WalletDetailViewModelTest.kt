package com.youssefsolh.personalwallet.presentation.viewmodel

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.SavedEntryNotice
import com.youssefsolh.personalwallet.presentation.home.CategoryNames
import com.youssefsolh.personalwallet.presentation.home.ListFilters
import com.youssefsolh.personalwallet.presentation.home.TransactionSearch
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.LocaleRule
import com.youssefsolh.personalwallet.testutil.matches
import com.youssefsolh.personalwallet.testutil.noDebts
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** The search itself is tested in TransactionSearchTest, deleting a transaction in TransactionActionsViewModelTest. */
@OptIn(ExperimentalCoroutinesApi::class)
class WalletDetailViewModelTest {

    @get:Rule
    val locale = LocaleRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: WalletDetailViewModel
    private val walletRepository: WalletRepository = mockk()
    private val transactionRepository: TransactionRepository = mockk()
    private val categoryRepository: CategoryRepository = mockk()
    private val currencyRepository: CurrencyRepository = mockk()
    private val deleteWalletUseCase: DeleteWalletUseCase = mockk()
    private val savedEntries = SavedEntries()
    private val csvExporter: CsvExporter = mockk()

    private val wallet = Wallet(id = "wallet1", name = "Everyday", balance = BigDecimal("1000.00"), currency = "USD", currencySymbol = "$")
    private val savings = Wallet(id = "wallet2", name = "Savings", balance = BigDecimal("50.00"), currency = "EUR", currencySymbol = "€")

    private val food = Category(id = "cat1", name = "Food", icon = "🍔", color = "#FF0000", type = TransactionType.EXPENSE)
    private val transferCategory = SystemCategories.all().first { it.id == SystemCategories.TRANSFER }

    private val lunch = Transaction(
        id = "tx1",
        amount = BigDecimal("50.00"),
        type = TransactionType.EXPENSE,
        description = "Lunch",
        categoryId = "cat1",
        fromWalletId = "wallet1",
        toWalletId = null
    )
    private val moveToSavings = Transaction(
        id = "tx2",
        amount = BigDecimal("100.00"),
        type = TransactionType.TRANSFER,
        description = "",
        categoryId = SystemCategories.TRANSFER,
        fromWalletId = "wallet1",
        toWalletId = "wallet2",
        destinationAmount = BigDecimal("92.00")
    )

    private val wallets = MutableStateFlow(listOf(wallet, savings))
    private val transactions = MutableStateFlow(listOf(lunch))

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { walletRepository.getAllWallets() } returns wallets
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food, transferCategory))
        every { currencyRepository.getAllCurrencies() } returns
            flowOf(listOf(Currency("USD", "Dollar", "$", BigDecimal.ONE, isDefault = true)))
        transactionsCanBeRead()
        val names: CategoryNames = mockk {
            every { inUse() } returns { it.name }
            every { ofFees() } returns "Transfer fee"
        }
        viewModel = WalletDetailViewModel(
            search = TransactionSearch(
                ListTransactionsUseCase(transactionRepository, categoryRepository, walletRepository, currencyRepository, photosOf(), noDebts()),
                SumTransactionsUseCase(transactionRepository, walletRepository, currencyRepository),
                categoryRepository, walletRepository, mockk { coEvery { observeTags() } returns flowOf(emptyList()) }, FakeDebitCards(), GetPeriodsUseCase(FakePeriodSettings()), names, testDispatcher
            ),
            deleteWalletUseCase = deleteWalletUseCase,
            csvExporter = csvExporter,
            savedEntries = savedEntries
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun transactionsCanBeRead() {
        coEvery { transactionRepository.search(any(), any()) } answers {
            val filter = firstArg<TransactionFilter>()
            val limit = secondArg<Int?>() ?: Int.MAX_VALUE
            transactions.map { all -> all.filter(filter::matches).take(limit) }
        }
        coEvery { transactionRepository.amounts(any()) } returns flowOf(emptyList())
    }

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    private fun load() {
        viewModel.loadWallet("wallet1")
        idle()
    }

    private val state get() = viewModel.uiState.value
    private val rows get() = state.list.rows.map { it.item }.toList()

    @Test
    fun `starts out loading`() {
        assertThat(state.list.isLoading).isTrue()
        assertThat(state.wallet).isNull()
        assertThat(rows).isEmpty()
        assertThat(state.error).isNull()
        assertThat(state.list.isNarrowed).isFalse()
    }

    @Test
    fun `shows the wallet with its transactions and their categories`() = runTest {
        load()

        assertThat(state.list.isLoading).isFalse()
        assertThat(state.error).isNull()
        assertThat(state.wallet).isEqualTo(wallet)
        val row = rows.single()
        assertThat(row.transaction).isEqualTo(lunch)
        assertThat(row.category).isEqualTo(food)
        assertThat(row.unit).isEqualTo(MoneyUnit("$", decimals = 2))
        assertThat(row.isIncoming).isFalse()
        assertThat(row.amountInWallet).isEqualTo(BigDecimal("50.00"))
    }

    @Test
    fun `the first load does not wait for the search delay`() = runTest {
        viewModel.loadWallet("wallet1")
        testDispatcher.scheduler.runCurrent()

        assertThat(state.wallet).isEqualTo(wallet)
    }

    @Test
    fun `the balance and the list follow changes without a reload`() = runTest {
        load()

        wallets.value = listOf(wallet.copy(balance = BigDecimal("900.00")), savings)
        transactions.value = listOf(lunch, moveToSavings)
        idle()

        assertThat(state.wallet?.balance).isEqualTo(BigDecimal("900.00"))
        assertThat(rows.map { it.transaction.id }).containsExactly("tx1", "tx2").inOrder()
    }

    @Test
    fun `a transfer is seen from this wallet and names the one on the other side`() = runTest {
        transactions.value = listOf(moveToSavings)
        load()

        val row = rows.single()
        assertThat(row.isIncoming).isFalse()
        assertThat(row.otherWalletName).isEqualTo("Savings")
        assertThat(row.category).isEqualTo(transferCategory)
        assertThat(row.amountInWallet).isEqualTo(BigDecimal("100.00"))
    }

    @Test
    fun `a transfer from a wallet that was deleted has no name for it`() = runTest {
        transactions.value = listOf(moveToSavings.copy(fromWalletId = "gone", toWalletId = "wallet1"))
        load()

        val row = rows.single()
        assertThat(row.isIncoming).isTrue()
        assertThat(row.otherWalletName).isNull()
        // Incoming transfers show what was credited to this wallet
        assertThat(row.amountInWallet).isEqualTo(BigDecimal("92.00"))
    }

    @Test
    fun `a wallet that does not exist is an error, not an endless spinner`() = runTest {
        viewModel.loadWallet("missing")
        idle()

        assertThat(state.list.isLoading).isFalse()
        assertThat(state.wallet).isNull()
        assertThat(state.error).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
    }

    @Test
    fun `a failed load can be retried`() = runTest {
        coEvery { transactionRepository.search(any(), any()) } throws IllegalStateException("database is locked")
        load()

        // The exception's own text is never shown
        assertThat(state.error).isEqualTo(UiText.Resource(R.string.transactions_load_failed))
        assertThat(state.list.isLoading).isFalse()

        transactionsCanBeRead()
        viewModel.searchActions.onRetry()
        idle()

        assertThat(state.error).isNull()
        assertThat(state.wallet).isEqualTo(wallet)
    }

    @Test
    fun `asking for the same wallet again does not start over`() = runTest {
        load()
        viewModel.loadWallet("wallet1")
        viewModel.onShown()
        idle()

        coVerify(exactly = 1) { transactionRepository.search(any(), any()) }
    }

    @Test
    fun `search and filters look only at this wallet`() = runTest {
        transactions.value = listOf(lunch, lunch.copy(id = "elsewhere", fromWalletId = "wallet2"), moveToSavings)
        load()

        viewModel.searchActions.onTextChanged("lunch")
        viewModel.searchActions.onFiltersChanged(ListFilters(type = TransactionType.EXPENSE, categoryId = "cat1"))
        idle()

        assertThat(rows.map { it.transaction.id }).containsExactly("tx1")
        assertThat(state.list.filters.count).isEqualTo(2)
        assertThat(state.list.isNarrowed).isTrue()

        viewModel.searchActions.onClear()
        idle()
        assertThat(rows.map { it.transaction.id }).containsExactly("tx1", "tx2").inOrder()
        assertThat(state.list.isNarrowed).isFalse()
    }

    @Test
    fun `deleting the wallet closes the screen without reporting it missing`() = runTest {
        coEvery { deleteWalletUseCase("wallet1") } returns Result.success(Unit)
        load()

        viewModel.deleteWallet()
        // The wallet list drops the wallet as part of the delete
        wallets.value = listOf(savings)
        idle()

        assertThat(state.walletDeleted).isTrue()
        assertThat(state.error).isNull()
        assertThat(savedEntries.notice.value).isEqualTo(SavedEntryNotice(uiText(R.string.deleted_notice, wallet.name)))
    }

    @Test
    fun `a failed wallet delete shows a message and keeps the wallet`() = runTest {
        coEvery { deleteWalletUseCase("wallet1") } returns Result.failure(IllegalStateException("boom"))
        load()

        viewModel.deleteWallet()
        idle()

        assertThat(state.walletDeleted).isFalse()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.wallet_delete_failed))
        assertThat(state.wallet).isEqualTo(wallet)
        viewModel.clearMessage()
        assertThat(state.message).isNull()
    }

    @Test
    fun `exporting with nothing shown says so and writes no file`() = runTest {
        transactions.value = emptyList()
        load()

        viewModel.exportCsv(detailed = false)
        idle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.export_nothing))
        assertThat(state.exportedFile).isNull()
        coVerify(exactly = 0) { csvExporter.export(any(), any(), any()) }
    }

    @Test
    fun `exporting hands the shown rows to the exporter and offers the file once`() = runTest {
        val file = mockk<Uri>()
        coEvery { csvExporter.export(any(), any(), any()) } returns Result.success(file)
        load()
        val shown = rows

        viewModel.exportCsv(detailed = true)
        idle()

        coVerify(exactly = 1) { csvExporter.export(shown, "Everyday", true) }
        assertThat(state.exportedFile).isEqualTo(file)
        assertThat(state.isExporting).isFalse()

        viewModel.onExportShared()
        assertThat(state.exportedFile).isNull()
    }

    @Test
    fun `a failed export shows a message`() = runTest {
        coEvery { csvExporter.export(any(), any(), any()) } returns
            Result.failure(java.io.IOException("No space left on device"))
        load()

        viewModel.exportCsv(detailed = false)
        idle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.export_failed))
        assertThat(state.exportedFile).isNull()
        assertThat(state.isExporting).isFalse()
    }

    @Test
    fun `a long history is read in steps, and exported whole`() = runTest {
        transactions.value = (1..450).map { lunch.copy(id = "t$it") }
        val exported = slot<List<TransactionWithCategory>>()
        coEvery { csvExporter.export(capture(exported), any(), any()) } returns Result.failure(IllegalStateException())
        load()
        assertThat(rows).hasSize(200)
        assertThat(state.list.hasMore).isTrue()

        viewModel.searchActions.onLoadMore()
        viewModel.searchActions.onLoadMore()
        idle()
        assertThat(rows).hasSize(400)

        viewModel.exportCsv(detailed = false)
        idle()
        assertThat(exported.captured).hasSize(450)

        viewModel.searchActions.onLoadMore()
        idle()
        assertThat(rows).hasSize(450)
        assertThat(state.list.hasMore).isFalse()
    }

    @Test
    fun `an export that can not read everything writes no file`() = runTest {
        transactions.value = (1..450).map { lunch.copy(id = "t$it") }
        load()
        coEvery { transactionRepository.search(any(), null) } throws IllegalStateException("out of memory")

        viewModel.exportCsv(detailed = false)
        idle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.export_failed))
        coVerify(exactly = 0) { csvExporter.export(any(), any(), any()) }
    }
}
