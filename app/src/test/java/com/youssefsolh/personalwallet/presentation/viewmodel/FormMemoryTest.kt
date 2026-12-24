package com.youssefsolh.personalwallet.presentation.viewmodel

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetViewModel
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** On Robolectric for its Bundle, which is what Android keeps while an app is closed. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FormMemoryTest {

    /** The handle a view model gets after Android closed the app and the user came back. */
    @SuppressLint("RestrictedApi")
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle =
        SavedStateHandle.createHandle(savedStateProvider().saveState(), null)

    @Test
    fun `what was typed last comes back`() {
        val before = SavedStateHandle()
        var amount = "1"
        before.keepForm { mapOf("amount" to amount, "category" to null) }
        amount = "12.50"

        assertThat(before.afterProcessDeath().keptForm()).containsExactly("amount", "12.50", "category", null)
    }

    @Test
    fun `a new form has nothing to bring back`() {
        assertThat(SavedStateHandle().keptForm()).isNull()
        val saved = SavedStateHandle().apply { keepForm { null } }
        assertThat(saved.afterProcessDeath().keptForm()).isNull()
    }

    private val lunch = Transaction(
        id = "tx1", amount = BigDecimal("12.50"), type = TransactionType.EXPENSE, description = "Lunch", categoryId = "food",
        fromWalletId = "cash", toWalletId = null, timestamp = 1_000L
    )

    private fun openEntryForm(handle: SavedStateHandle): AddTransactionViewModel {
        val food = Category(id = "food", name = "Food", icon = "x", color = "#000000", type = TransactionType.EXPENSE)
        val wallets = listOf("cash", "card").map { Wallet(id = it, name = it, balance = BigDecimal.TEN) }
        return AddTransactionViewModel(
            addTransactionUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(Unit) },
            getCategoriesUseCase = mockk { coEvery { this@mockk(any()) } returns flowOf(listOf(food)) },
            getAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(wallets) },
            getTransactionByIdUseCase = mockk { coEvery { this@mockk(any()) } returns lunch },
            updateTransactionUseCase = mockk(),
            getCategoryByIdUseCase = mockk { coEvery { evenIfDeleted(any()) } returns food },
            getEntryHabitsUseCase = mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
            findDescriptionsUseCase = mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
            savedEntries = SavedEntries(),
            savedState = handle
        )
    }

    @Test
    fun `a new entry comes back with everything on it, and is the same one`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val before = SavedStateHandle()
            val form = openEntryForm(before).apply {
                start(walletId = "card")
                onAmountChanged("4.2")
                onDescriptionChanged("Tea")
                onCategoryCreated("food")
                onDatePicked(0L)
            }
            val left = form.uiState.value
            val back = openEntryForm(before.afterProcessDeath()).apply { start(walletId = "card") }.uiState.value

            // The id too: photos taken for it are kept under that id
            assertThat(back.recordId).isEqualTo(left.recordId)
            assertThat(listOf(back.amount, back.description, back.categoryId, back.sourceWalletId, back.timestamp, back.byHand))
                .containsExactly("4.2", "Tea", "food", "card", left.timestamp, left.byHand).inOrder()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a form that comes back a day later is still about today`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val yesterday = Bundle().apply { putString("type", "EXPENSE"); putString("amount", "4"); putString("timestamp", "5") }
            val opened = System.currentTimeMillis()
            val form = openEntryForm(SavedStateHandle(mapOf("form" to yesterday))).apply {
                start()
                save()
            }
            assertThat(form.uiState.value.isSaved).isTrue()
            assertThat(form.uiState.value.timestamp).isAtLeast(opened)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `changes to a stored entry come back, and what became a new entry stays one`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val editing = SavedStateHandle()
            openEntryForm(editing).apply {
                start(transactionId = "tx1")
                onAmountChanged("13")
            }
            val edited = openEntryForm(editing.afterProcessDeath()).apply { start(transactionId = "tx1") }
            assertThat(edited.uiState.value.isEditMode).isTrue()
            assertThat(edited.uiState.value.recordId).isEqualTo("tx1")
            assertThat(edited.uiState.value.amount).isEqualTo("13")

            val copying = SavedStateHandle()
            val copyId = openEntryForm(copying).run {
                start(transactionId = "tx1")
                repeat()
                uiState.value.recordId
            }
            val copy = openEntryForm(copying.afterProcessDeath()).apply { start(transactionId = "tx1") }
            assertThat(copy.uiState.value.isEditMode).isFalse()
            assertThat(copy.uiState.value.recordId).isEqualTo(copyId)
            assertThat(copy.uiState.value.description).isEqualTo("Lunch")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `an open budget form comes back once its budgets are read`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val food = Category(id = "food", name = "Food", icon = "x", color = "#000000", type = TransactionType.EXPENSE)
            val getStatus: GetBudgetStatusUseCase = mockk()
            coEvery { getStatus(any()) } returns Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), emptyList()))
            val getCategories: GetCategoriesUseCase = mockk()
            coEvery { getCategories(any()) } returns flowOf(listOf(food))
            fun open(handle: SavedStateHandle) =
                EditBudgetViewModel(getStatus, getCategories, GetPeriodsUseCase(FakePeriodSettings()), mockk(), mockk(), handle)
                    .apply { start(null) }

            val before = SavedStateHandle()
            open(before).apply {
                onCategorySelected(food)
                onAmountChanged("150")
                onPeriodSelected(BudgetPeriod.WEEK)
                onCarriesOverChanged(true)
            }

            with(open(before.afterProcessDeath()).uiState.value) {
                assertThat(category).isEqualTo(food)
                assertThat(amount).isEqualTo("150")
                assertThat(period).isEqualTo(BudgetPeriod.WEEK)
                assertThat(carriesOver).isTrue()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
