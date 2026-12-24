package com.youssefsolh.personalwallet.presentation.viewmodel

import android.annotation.SuppressLint
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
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
