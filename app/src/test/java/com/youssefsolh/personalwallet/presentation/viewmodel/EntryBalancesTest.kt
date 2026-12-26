package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.sharedExpense
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The form with the real rules behind it: whatever is saved, repeated and undone, the balances agree with the history. */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryBalancesTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val undo = UndoSavedEntryUseCase(store.transactionRepository, delete, updater, store.runner)
    private val check = CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner)
    private val savedEntries = SavedEntries()

    private val food = Category(id = "food", name = "Food", icon = "x", color = "#000000", type = TransactionType.EXPENSE)
    private val categories: CategoryRepository = mockk {
        coEvery { getCategoriesByType(any()) } returns flowOf(listOf(food))
        coEvery { getCategoryEvenIfDeleted(any()) } returns food
    }

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.9333")
        for ((id, currency) in listOf("cash" to "USD", "trip" to "EUR")) {
            val start = BigDecimal("100.00")
            store.wallets[id] = Wallet(id = id, name = id, balance = start, openingBalance = start, currency = currency)
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun form() = AddTransactionViewModel(
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        GetCategoriesUseCase(categories),
        GetAllWalletsUseCase(store.walletRepository),
        GetTransactionByIdUseCase(store.transactionRepository),
        UpdateTransactionUseCase(store.transactionRepository, updater, store.runner),
        GetCategoryByIdUseCase(categories),
        mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
        mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
        store.currencyRepository,
        savedEntries,
        mockk(),
        FakeDebitCards(),
        store.sharedExpense(categories)
    )

    private fun balances() = store.wallets.values.map { it.balance.toPlainString() }

    private suspend fun assertHistoryAgrees() = assertThat(check().getOrThrow()).isEmpty()

    /** Saves what is on the form, and returns the balances before that. */
    private fun AddTransactionViewModel.saveIt(): List<String> {
        val before = balances()
        save()
        assertThat(uiState.value.isSaved).isTrue()
        assertThat(balances()).isNotEqualTo(before)
        return before
    }

    private suspend fun undoLast(before: List<String>) {
        assertHistoryAgrees()
        undo(savedEntries.notice.value!!.entry!!).getOrThrow()
        assertThat(balances()).isEqualTo(before)
        assertHistoryAgrees()
    }

    private fun only(): Transaction = store.transactions.values.single { !it.isDeleted }

    @Test
    fun `an expense, written down, repeated and undone`() = runTest {
        form().apply {
            start(walletId = "cash")
            onAmountChanged("3.50")
            saveIt()
        }
        assertThat(balances()).containsExactly("96.50", "100.00").inOrder()

        val before = form().apply { start(repeatId = only().id) }.saveIt()
        assertThat(balances()).containsExactly("93.00", "100.00").inOrder()
        undoLast(before)
    }

    @Test
    fun `a transfer between currencies, repeated and undone`() = runTest {
        form().apply {
            start(type = TransactionType.TRANSFER)
            onAmountChanged("10.01")
            saveIt()
        }
        assertThat(balances()).containsExactly("89.99", "109.34").inOrder()
        // The rate has changed by the time it is repeated
        store.addCurrency("EUR", "0.8111")

        val before = form().apply { start(repeatId = only().id) }.saveIt()
        assertThat(balances()).containsExactly("79.98", "117.46").inOrder()
        undoLast(before)
    }

    @Test
    fun `an edited transfer goes back to exactly what it was`() = runTest {
        form().apply {
            start(type = TransactionType.TRANSFER)
            onAmountChanged("10.01")
            saveIt()
        }
        val original = only()
        val before = form().apply {
            start(transactionId = original.id)
            onAmountChanged("0.02")
        }.saveIt()
        undoLast(before)
        assertThat(only()).isEqualTo(original)
    }
}
