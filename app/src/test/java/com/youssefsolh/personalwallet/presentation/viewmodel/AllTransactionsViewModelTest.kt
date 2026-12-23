package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AllTransactionsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val transactionRepository: TransactionRepository = mockk()
    private val categoryRepository: CategoryRepository = mockk()
    private val walletRepository: WalletRepository = mockk()
    private val viewModel by lazy { AllTransactionsViewModel(transactionRepository, categoryRepository, walletRepository) }
    private val state get() = viewModel.uiState.value

    private val bank = Wallet(id = "bank", name = "Bank", balance = BigDecimal.ZERO, currencySymbol = "$")
    private val eur = Wallet(id = "eur", name = "Trip", balance = BigDecimal.ZERO, currency = "EUR", currencySymbol = "€")

    private fun transaction(id: String, type: TransactionType, from: String?, to: String?, received: String? = null) = Transaction(
        id = id, amount = BigDecimal("10.00"), type = type, description = "", categoryId = "c", fromWalletId = from,
        toWalletId = to, destinationAmount = received?.let { BigDecimal(it) }
    )

    @Before
    fun setup() {
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } returns flowOf(emptyList())
        coEvery { walletRepository.getAllWallets() } returns flowOf(listOf(bank, eur))
    }

    @Test
    fun `each row is seen from a wallet that still exists`() = runTest(testDispatcher) {
        coEvery { transactionRepository.search(any(), any(), any(), any()) } returns flowOf(
            listOf(
                transaction("move", TransactionType.TRANSFER, "bank", "eur", received = "9.00"),
                transaction("from deleted", TransactionType.TRANSFER, "gone", "eur", received = "9.00"),
                transaction("pay", TransactionType.INCOME, null, "bank"),
                transaction("both deleted", TransactionType.TRANSFER, "gone", "gone too")
            )
        )
        viewModel
        advanceUntilIdle()

        assertThat(state.rows.map { it.walletName }).containsExactly("Bank", "Trip", "Bank", null).inOrder()
        assertThat(state.rows.map { it.item.displayAmount }.take(3)).containsExactly("-$10.00", "+€9.00", "+$10.00").inOrder()
    }

    @Test
    fun `searching and filtering ask the database`() = runTest(testDispatcher) {
        coEvery { transactionRepository.search(any(), any(), any(), any()) } returns flowOf(emptyList())
        viewModel
        advanceUntilIdle()
        viewModel.onTypeSelected(TransactionType.INCOME)
        viewModel.onQueryChanged(" pay ")
        advanceUntilIdle()

        coVerify { transactionRepository.search(TransactionType.INCOME, null, "pay", any()) }
        assertThat(state.isLoading).isFalse()
    }

    @Test
    fun `a failed load can be tried again`() = runTest(testDispatcher) {
        coEvery { transactionRepository.search(any(), any(), any(), any()) } throws IllegalStateException("disk")
        viewModel
        advanceUntilIdle()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.transactions_load_failed))

        coEvery { transactionRepository.search(any(), any(), any(), any()) } returns flowOf(emptyList())
        viewModel.retry()
        advanceUntilIdle()
        assertThat(state.loadError).isNull()
    }

    @Test
    fun `a long history is read in steps`() = runTest(testDispatcher) {
        val history = (1..450).map { transaction("t$it", TransactionType.INCOME, null, "bank") }
        coEvery { transactionRepository.search(any(), any(), any(), any()) } answers { flowOf(history.take(arg<Int>(3))) }
        viewModel
        advanceUntilIdle()
        assertThat(state.rows).hasSize(200)

        // Reaching the end of the list is reported more than once
        viewModel.loadMore()
        viewModel.loadMore()
        advanceUntilIdle()
        assertThat(state.rows).hasSize(400)
        assertThat(state.hasMore).isTrue()

        viewModel.loadMore()
        advanceUntilIdle()
        assertThat(state.rows).hasSize(450)
        assertThat(state.hasMore).isFalse()
    }
}
