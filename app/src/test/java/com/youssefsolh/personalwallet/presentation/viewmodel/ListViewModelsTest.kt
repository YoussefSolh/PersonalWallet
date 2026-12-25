package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedCategory
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
import java.math.BigDecimal

/** The lists of categories and of recurring transactions. */
@OptIn(ExperimentalCoroutinesApi::class)
class ListViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()
    private val getCategories: GetCategoriesUseCase = mockk()
    private val food = Category(id = "food", name = "Food", icon = "🍎", color = "#000000", type = TransactionType.EXPENSE)
    private val pay = food.copy(id = "pay", name = "Pay", type = TransactionType.INCOME)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { getCategories(TransactionType.EXPENSE) } returns flowOf(listOf(food))
        coEvery { getCategories(TransactionType.INCOME) } returns flowOf(listOf(pay))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `categories are listed by type, and deleting one says how it went`() = runTest(testDispatcher) {
        val delete: DeleteCategoryUseCase = mockk()
        val mine = DeletedCategory(food.copy(id = "mine", name = "Hobbies"), subcategoryIds = listOf("painting"))
        coEvery { delete("mine") } returns Result.success(mine)
        coEvery { delete.undo(mine) } returns Result.success(Unit)
        coEvery { delete("food") } returns Result.failure(DomainException(DomainError.CATEGORY_NOT_FOUND))
        val savedEntries = SavedEntries()
        val viewModel = CategoryListViewModel(getCategories, delete, savedEntries)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.expense).containsExactly(food)
        assertThat(viewModel.uiState.value.income).containsExactly(pay)

        viewModel.delete("mine")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isNull()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(UiText.Resource(R.string.deleted_notice, listOf("Hobbies")))
        assertThat(notice.undo!!.act()).isTrue()
        coVerify { delete.undo(mine) }

        viewModel.delete("food")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.error_category_not_found))
    }

    @Test
    fun `categories that could not be loaded can be tried again`() = runTest(testDispatcher) {
        coEvery { getCategories(TransactionType.INCOME) } throws IllegalStateException("disk")
        val viewModel = CategoryListViewModel(getCategories, mockk(), SavedEntries())
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.loadError).isEqualTo(UiText.Resource(R.string.categories_load_failed))

        coEvery { getCategories(TransactionType.INCOME) } returns flowOf(listOf(pay))
        viewModel.retry()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.loadError).isNull()
        assertThat(viewModel.uiState.value.income).containsExactly(pay)
    }

    @Test
    fun `recurring transactions are in order of their next date, paused ones last`() = runTest(testDispatcher) {
        fun rule(id: String, date: Long, paused: Boolean = false) = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "food",
            fromWalletId = "cash", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = date, isPaused = paused
        )
        val rules: RecurringTransactionRepository = mockk()
        coEvery { rules.getAll() } returns flowOf(listOf(rule("paused", 1, paused = true), rule("later", 3), rule("next", 2)))
        val categories: CategoryRepository = mockk()
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food))
        val wallets: GetAllWalletsUseCase = mockk()
        coEvery { wallets() } returns flowOf(listOf(Wallet(id = "cash", name = "Cash", balance = BigDecimal.ZERO)))

        val viewModel = RecurringListViewModel(rules, categories, wallets, mockk(), mockk(), mockk(), mockk(), FakeDailyWork(), ChoreSignal())
        advanceUntilIdle()

        val rows = viewModel.uiState.value.rows
        assertThat(rows.map { it.rule.id }).containsExactly("next", "later", "paused").inOrder()
        assertThat(rows.first().fromWallet?.name).isEqualTo("Cash")
        assertThat(rows.first().category).isEqualTo(food)
    }
}
