package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetWalletByIdUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class AddWalletViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: AddWalletViewModel
    private val createWalletUseCase: CreateWalletUseCase = mockk()
    private val getWalletByIdUseCase: GetWalletByIdUseCase = mockk()
    private val editWalletUseCase: EditWalletUseCase = mockk()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        viewModel = AddWalletViewModel(createWalletUseCase, getWalletByIdUseCase, editWalletUseCase)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state has defaults`() {
        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.isSuccess).isFalse()
        assertThat(state.error).isNull()
        assertThat(state.wallet).isNull()
        assertThat(state.currencyLocked).isFalse()
    }

    @Test
    fun `create passes the exact amount`() = runTest {
        coEvery { createWalletUseCase("Cash", BigDecimal("0.10"), "USD") } returns Unit

        viewModel.createWallet("Cash", BigDecimal("0.10"), "USD")
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.isSuccess).isTrue()
        coVerify { createWalletUseCase("Cash", BigDecimal("0.10"), "USD") }
    }

    @Test
    fun `create failure sets the error`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any()) } throws IllegalStateException("boom")

        viewModel.createWallet("Cash", BigDecimal.ONE, "USD")
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.error).isEqualTo("boom")
        assertThat(viewModel.uiState.value.isLoading).isFalse()
    }

    @Test
    fun `loading a wallet with transactions locks the currency`() = runTest {
        val wallet = Wallet(id = "w", name = "Bank", balance = BigDecimal("5"), currency = "EUR")
        coEvery { getWalletByIdUseCase("w") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w") } returns true

        viewModel.loadWallet("w")
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.wallet).isEqualTo(wallet)
        assertThat(viewModel.uiState.value.currencyLocked).isTrue()
    }

    @Test
    fun `loading a missing wallet sets an error`() = runTest {
        coEvery { getWalletByIdUseCase("w") } returns null

        viewModel.loadWallet("w")
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.error).isNotNull()
    }

    @Test
    fun `update goes through the edit use case`() = runTest {
        coEvery { editWalletUseCase("w", "Bank", BigDecimal("12.34"), "USD") } returns Result.success(Unit)

        viewModel.updateWallet("w", "Bank", BigDecimal("12.34"), "USD")
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.isSuccess).isTrue()
    }

    @Test
    fun `update failure shows the reason`() = runTest {
        coEvery { editWalletUseCase(any(), any(), any(), any()) } returns Result.failure(IllegalStateException("locked"))

        viewModel.updateWallet("w", "Bank", BigDecimal.ONE, "EUR")
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.error).isEqualTo("locked")
        assertThat(viewModel.uiState.value.isSuccess).isFalse()
    }
}
