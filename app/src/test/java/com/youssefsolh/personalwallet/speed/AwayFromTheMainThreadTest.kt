package com.youssefsolh.personalwallet.speed

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import java.math.BigDecimal
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * What adds up years of transactions does it where calculations belong, whoever asks for it. Several screens ask on the
 * main thread, which has the screen to draw.
 */
class AwayFromTheMainThreadTest {

    private val store = InMemoryWalletStore()
    private val calculator = Executors.newSingleThreadExecutor { Thread(it, "calculator") }.asCoroutineDispatcher()

    /** Where the wallets are read, which each of them needs. */
    private val threads = CopyOnWriteArraySet<String>()
    private val wallets = object : WalletRepository by store.walletRepository {
        override suspend fun getAllWallets(): Flow<List<Wallet>> = flow {
            // With coroutine debugging on, the name of the coroutine is added to that of the thread
            threads += Thread.currentThread().name.substringBefore(" @")
            emit(listOf(Wallet(id = "cash", name = "Cash", balance = BigDecimal.TEN, currency = "USD")))
        }
    }

    @After
    fun close() = calculator.close()

    @Test
    fun `what is left of the budgets`() {
        val budgets: BudgetRepository = mockk { coEvery { getBudgets() } returns flowOf(emptyList()) }
        val categories: CategoryRepository = mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) }
        val getStatus = GetBudgetStatusUseCase(
            budgets, categories, store.currencyRepository,
            ReportAmounts(store.transactionRepository, wallets, store.currencyRepository),
            GetPeriodsUseCase(FakePeriodSettings()), background = calculator
        )
        runBlocking { getStatus(now = 0L).getOrThrow() }
        assertThat(threads).containsExactly("calculator")
    }

    @Test
    fun `the plans of the savings goals`() {
        val observe = ObserveGoalsUseCase(
            wallets, store.transactionRepository, store.currencyRepository, GetPeriodsUseCase(FakePeriodSettings()), background = calculator
        )
        runBlocking { observe().first() }
        assertThat(threads).containsExactly("calculator")
    }
}
