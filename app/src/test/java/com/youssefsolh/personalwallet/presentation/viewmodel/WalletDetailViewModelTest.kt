package com.youssefsolh.personalwallet.presentation.viewmodel

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class WalletDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: WalletDetailViewModel
    private val walletRepository: WalletRepository = mockk()
    private val transactionRepository: TransactionRepository = mockk()
    private val categoryRepository: CategoryRepository = mockk()
    private val deleteTransactionUseCase: DeleteTransactionUseCase = mockk()
    private val undoDeleteTransactionUseCase: UndoDeleteTransactionUseCase = mockk()
    private val deleteWalletUseCase: DeleteWalletUseCase = mockk()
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
        coEvery {
            transactionRepository.getTransactionsByWalletFiltered(any(), any(), any(), any(), any(), any(), any())
        } returns transactions
        viewModel = WalletDetailViewModel(
            walletRepository = walletRepository,
            transactionRepository = transactionRepository,
            categoryRepository = categoryRepository,
            deleteTransactionUseCase = deleteTransactionUseCase,
            undoDeleteTransactionUseCase = undoDeleteTransactionUseCase,
            deleteWalletUseCase = deleteWalletUseCase,
            csvExporter = csvExporter
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    private fun load() {
        viewModel.loadWallet("wallet1")
        idle()
    }

    @Test
    fun `starts out loading`() {
        val state = viewModel.uiState.value
        assertThat(state.isLoading).isTrue()
        assertThat(state.wallet).isNull()
        assertThat(state.transactions).isEmpty()
        assertThat(state.error).isNull()
        assertThat(state.isNarrowed).isFalse()
    }

    @Test
    fun `shows the wallet with its transactions and their categories`() = runTest {
        load()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.error).isNull()
        assertThat(state.wallet).isEqualTo(wallet)
        assertThat(state.transactions).hasSize(1)
        val row = state.transactions.single()
        assertThat(row.transaction).isEqualTo(lunch)
        assertThat(row.category).isEqualTo(food)
        assertThat(row.unit).isEqualTo(MoneyUnit("$", decimals = 2))
        assertThat(row.displayAmount).isEqualTo("-$50.00")
    }

    @Test
    fun `the categories offered as filters leave out the app's own`() = runTest {
        load()

        assertThat(viewModel.uiState.value.categories).containsExactly(food)
    }

    @Test
    fun `the first load does not wait for the search delay`() = runTest {
        viewModel.loadWallet("wallet1")
        testDispatcher.scheduler.runCurrent()

        assertThat(viewModel.uiState.value.wallet).isEqualTo(wallet)
    }

    @Test
    fun `the balance and the list follow changes without a reload`() = runTest {
        load()

        wallets.value = listOf(wallet.copy(balance = BigDecimal("900.00")), savings)
        transactions.value = listOf(lunch, moveToSavings)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.wallet?.balance).isEqualTo(BigDecimal("900.00"))
        assertThat(state.transactions.map { it.transaction.id }).containsExactly("tx1", "tx2").inOrder()
    }

    @Test
    fun `a transfer names the wallet on the other side`() = runTest {
        transactions.value = listOf(moveToSavings)
        load()

        val row = viewModel.uiState.value.transactions.single()
        assertThat(row.isIncoming).isFalse()
        assertThat(row.otherWalletName).isEqualTo("Savings")
        assertThat(row.category).isEqualTo(transferCategory)
        assertThat(row.displayAmount).isEqualTo("-$100.00")
    }

    @Test
    fun `a transfer from a wallet that was deleted has no name for it`() = runTest {
        transactions.value = listOf(moveToSavings.copy(fromWalletId = "gone", toWalletId = "wallet1"))
        load()

        val row = viewModel.uiState.value.transactions.single()
        assertThat(row.isIncoming).isTrue()
        assertThat(row.otherWalletName).isNull()
        // Incoming transfers show what was credited to this wallet
        assertThat(row.displayAmount).isEqualTo("+$92.00")
    }

    @Test
    fun `a wallet that does not exist is an error, not an endless spinner`() = runTest {
        viewModel.loadWallet("missing")
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.wallet).isNull()
        assertThat(state.error).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
    }

    @Test
    fun `a failed load can be retried`() = runTest {
        coEvery {
            transactionRepository.getTransactionsByWalletFiltered(any(), any(), any(), any(), any(), any(), any())
        } throws IllegalStateException("database is locked")
        load()

        // The exception's own text is never shown
        assertThat(viewModel.uiState.value.error).isEqualTo(UiText.Resource(R.string.wallet_load_failed))
        assertThat(viewModel.uiState.value.isLoading).isFalse()

        coEvery {
            transactionRepository.getTransactionsByWalletFiltered(any(), any(), any(), any(), any(), any(), any())
        } returns transactions
        viewModel.refresh()
        idle()

        assertThat(viewModel.uiState.value.error).isNull()
        assertThat(viewModel.uiState.value.wallet).isEqualTo(wallet)
    }

    @Test
    fun `asking for the same wallet again does not start over`() = runTest {
        load()
        viewModel.loadWallet("wallet1")
        idle()

        coVerify(exactly = 1) {
            transactionRepository.getTransactionsByWalletFiltered(any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `typing a search waits for a pause and sends the trimmed text`() = runTest {
        load()

        viewModel.onSearchQueryChanged(" lun")
        viewModel.onSearchQueryChanged(" lunch ")
        assertThat(viewModel.uiState.value.searchQuery).isEqualTo(" lunch ")
        idle()

        coVerify(exactly = 1) {
            transactionRepository.getTransactionsByWalletFiltered("wallet1", null, null, null, null, "lunch", any())
        }
        coVerify(exactly = 0) {
            transactionRepository.getTransactionsByWalletFiltered("wallet1", null, null, null, null, "lun", any())
        }
        assertThat(viewModel.uiState.value.isNarrowed).isTrue()
    }

    @Test
    fun `filters are passed to the query and counted`() = runTest {
        load()

        viewModel.onFilterTypeChanged(TransactionType.EXPENSE)
        viewModel.onCategoryFilterChanged("cat1")
        viewModel.onPeriodChanged(TransactionPeriod.THIS_MONTH)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.filterType).isEqualTo(TransactionType.EXPENSE)
        assertThat(state.categoryFilterId).isEqualTo("cat1")
        assertThat(state.period).isEqualTo(TransactionPeriod.THIS_MONTH)
        assertThat(state.activeFilterCount).isEqualTo(3)
        coVerify {
            transactionRepository.getTransactionsByWalletFiltered(
                "wallet1", TransactionType.EXPENSE, "cat1", match { it > 0L }, null, null, any()
            )
        }
    }

    @Test
    fun `clearing the search and filters shows everything again`() = runTest {
        load()
        viewModel.onSearchQueryChanged("lunch")
        viewModel.onFilterTypeChanged(TransactionType.INCOME)
        idle()

        viewModel.clearSearchAndFilters()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.searchQuery).isEmpty()
        assertThat(state.filterType).isNull()
        assertThat(state.activeFilterCount).isEqualTo(0)
        assertThat(state.isNarrowed).isFalse()
    }

    @Test
    fun `deleting a transaction confirms it`() = runTest {
        coEvery { deleteTransactionUseCase(lunch) } returns Result.success(DeletedTransaction(lunch))
        load()

        viewModel.deleteTransaction(lunch)
        idle()

        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.transaction_deleted))
        assertThat(viewModel.uiState.value.undoableDeletion).isEqualTo(DeletedTransaction(lunch))
        viewModel.clearMessage()
        assertThat(viewModel.uiState.value.message).isNull()
    }

    @Test
    fun `a refused delete explains why and leaves the screen as it was`() = runTest {
        coEvery { deleteTransactionUseCase(lunch) } returns
            Result.failure(DomainException(DomainError.DEBT_SETTLED_CANNOT_DELETE))
        load()

        viewModel.deleteTransaction(lunch)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_debt_settled_delete))
        assertThat(state.error).isNull()
        assertThat(state.transactions).hasSize(1)
    }

    @Test
    fun `deleting the wallet closes the screen without reporting it missing`() = runTest {
        coEvery { deleteWalletUseCase("wallet1") } returns Result.success(Unit)
        load()

        viewModel.deleteWallet()
        // The wallet list drops the wallet as part of the delete
        wallets.value = listOf(savings)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.walletDeleted).isTrue()
        assertThat(state.error).isNull()
    }

    @Test
    fun `a failed wallet delete shows a message and keeps the wallet`() = runTest {
        coEvery { deleteWalletUseCase("wallet1") } returns Result.failure(IllegalStateException("boom"))
        load()

        viewModel.deleteWallet()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.walletDeleted).isFalse()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.wallet_delete_failed))
        assertThat(state.wallet).isEqualTo(wallet)
    }

    @Test
    fun `exporting with nothing shown says so and writes no file`() = runTest {
        transactions.value = emptyList()
        load()

        viewModel.exportCsv(detailed = false)
        idle()

        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.export_nothing))
        assertThat(viewModel.uiState.value.exportedFile).isNull()
        coVerify(exactly = 0) { csvExporter.export(any(), any(), any(), any()) }
    }

    @Test
    fun `exporting hands the shown rows to the exporter and offers the file once`() = runTest {
        val file = mockk<Uri>()
        coEvery { csvExporter.export(any(), any(), any(), any()) } returns Result.success(file)
        load()
        val shown = viewModel.uiState.value.transactions

        viewModel.exportCsv(detailed = true)
        idle()

        coVerify(exactly = 1) { csvExporter.export(shown, "Everyday", "USD", true) }
        assertThat(viewModel.uiState.value.exportedFile).isEqualTo(file)
        assertThat(viewModel.uiState.value.isExporting).isFalse()

        viewModel.onExportShared()
        assertThat(viewModel.uiState.value.exportedFile).isNull()
    }

    @Test
    fun `a failed export shows a message`() = runTest {
        coEvery { csvExporter.export(any(), any(), any(), any()) } returns
            Result.failure(java.io.IOException("No space left on device"))
        load()

        viewModel.exportCsv(detailed = false)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.export_failed))
        assertThat(state.exportedFile).isNull()
        assertThat(state.isExporting).isFalse()
    }

    @Test
    fun `an undo that is no longer possible is explained`() = runTest {
        coEvery { undoDeleteTransactionUseCase(DeletedTransaction(lunch)) } returns
            Result.failure(DomainException(DomainError.UNDO_NOT_POSSIBLE))
        load()

        viewModel.undoDelete(DeletedTransaction(lunch))
        idle()

        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.error_undo_not_possible))
    }

    @Test
    fun `a long history is read in steps, and exported whole`() = runTest {
        val history = (1..450).map { lunch.copy(id = "t$it") }
        coEvery {
            transactionRepository.getTransactionsByWalletFiltered(any(), any(), any(), any(), any(), any(), any())
        } answers { flowOf(history.take(arg<Int?>(6) ?: history.size)) }
        val exported = slot<List<TransactionWithCategory>>()
        coEvery { csvExporter.export(capture(exported), any(), any(), any()) } returns Result.failure(IllegalStateException())
        load()
        assertThat(viewModel.uiState.value.transactions).hasSize(200)
        assertThat(viewModel.uiState.value.hasMore).isTrue()

        viewModel.loadMore()
        viewModel.loadMore()
        idle()
        assertThat(viewModel.uiState.value.transactions).hasSize(400)

        viewModel.exportCsv(detailed = false)
        idle()
        assertThat(exported.captured).hasSize(450)

        viewModel.loadMore()
        idle()
        assertThat(viewModel.uiState.value.transactions).hasSize(450)
        assertThat(viewModel.uiState.value.hasMore).isFalse()
    }

    @Test
    fun `an export that can not read everything writes no file`() = runTest {
        val history = (1..450).map { lunch.copy(id = "t$it") }
        coEvery {
            transactionRepository.getTransactionsByWalletFiltered(any(), any(), any(), any(), any(), any(), any())
        } answers {
            val limit = arg<Int?>(6) ?: throw IllegalStateException("out of memory")
            flowOf(history.take(limit))
        }
        load()

        viewModel.exportCsv(detailed = false)
        idle()

        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.export_failed))
        coVerify(exactly = 0) { csvExporter.export(any(), any(), any(), any()) }
    }
}
