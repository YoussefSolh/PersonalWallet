package com.youssefsolh.personalwallet.presentation.viewmodel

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
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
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

    /** A form with two fields. It is null while it is being loaded. */
    private class Form(handle: SavedStateHandle) {
        val state = MutableStateFlow<Map<String, String?>?>(null)
        val memory = FormMemory(handle, state, notes = setOf("note")) { it }

        fun fill(vararg fields: Pair<String, String?>) = memory.filledIn { state.update { it.orEmpty() + fields } }
        fun type(vararg fields: Pair<String, String?>) = state.update { it.orEmpty() + fields }
        val hasChanges get() = runBlocking { memory.hasChanges.first() }
        val isUntouched get() = runBlocking { memory.isUntouched.first() }
    }

    @Test
    fun `only what the user does is a change, and taking it back by hand is none`() {
        val form = Form(SavedStateHandle())
        assertThat(form.hasChanges).isFalse()
        // It may still turn out to have something in it, from before Android closed the app
        assertThat(form.isUntouched).isFalse()
        form.fill("name" to "", "currency" to null)
        assertThat(form.hasChanges).isFalse()
        assertThat(form.isUntouched).isTrue()

        form.type("name" to "Holiday")
        // Read from the database a little later than the user began to type
        form.fill("currency" to "USD")
        assertThat(form.hasChanges).isTrue()
        assertThat(form.isUntouched).isFalse()
        form.type("name" to "")
        assertThat(form.hasChanges).isFalse()

        form.type("note" to "1")
        assertThat(form.hasChanges).isFalse()
        form.type("currency" to "EUR")
        assertThat(form.hasChanges).isTrue()
        form.state.value = null
        assertThat(form.hasChanges).isFalse()
    }

    @Test
    fun `after a break there is what the user had changed, and for the rest what holds now`() {
        val handle = SavedStateHandle()
        Form(handle).apply {
            fill("name" to "Rent", "date" to "1 January", "note" to null)
            type("name" to "Rent and heating", "note" to "1")
        }

        val back = Form(handle.afterProcessDeath())
        back.fill("name" to "Rent", "date" to "1 February", "note" to null)
        assertThat(back.memory.kept()).containsExactly("name", "Rent and heating", "date", "1 February", "note", "1")
        back.state.value = back.memory.kept()
        assertThat(back.hasChanges).isTrue()
        back.type("name" to "Rent")
        assertThat(back.hasChanges).isFalse()
    }

    /** Such as the default currency. Once the user has chosen another one, it is not filled in again. */
    @Test
    fun `after a break it still counts what the app had looked up for the form`() {
        val handle = SavedStateHandle()
        Form(handle).apply {
            fill("name" to "", "currency" to null)
            fill("currency" to "USD")
            type("currency" to "EUR")
        }
        val back = Form(handle.afterProcessDeath())
        back.fill("name" to "", "currency" to null)
        back.state.value = back.memory.kept()
        assertThat(back.hasChanges).isTrue()
        back.type("currency" to "USD")
        assertThat(back.hasChanges).isFalse()
    }

    @Test
    fun `a form that the app can't fill in again comes back as a whole`() {
        val handle = SavedStateHandle()
        Form(handle).apply {
            fill("amount" to "50", "wallet" to "cash")
            type("amount" to "20")
        }
        val back = Form(handle.afterProcessDeath())
        assertThat(back.memory.kept()).containsExactly("amount", "20", "wallet", "cash")
        back.state.value = back.memory.kept()
        assertThat(back.hasChanges).isTrue()
        back.type("amount" to "50")
        assertThat(back.hasChanges).isFalse()
    }

    @Test
    fun `nothing is lost when Android closes the app again before the form was loaded`() {
        val handle = SavedStateHandle()
        Form(handle).apply {
            fill("name" to "")
            type("name" to "Holiday")
        }
        val second = handle.afterProcessDeath()
        Form(second)
        val third = Form(second.afterProcessDeath())
        third.fill("name" to "")
        assertThat(third.memory.kept()).containsExactly("name", "Holiday")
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
            currencyRepository = mockk { every { getAllCurrencies() } returns flowOf(emptyList()) },
            savedEntries = SavedEntries(),
            instalmentsUseCase = mockk(),
            debitCardRepository = FakeDebitCards(),
            sharedExpense = noSharing(),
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
                EditBudgetViewModel(getStatus, getCategories, GetPeriodsUseCase(FakePeriodSettings()), mockk(), mockk(), SavedEntries(), handle)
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
