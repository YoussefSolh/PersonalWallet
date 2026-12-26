package com.youssefsolh.personalwallet.presentation.worth

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.worth.BelongingUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeBelongingRepository
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The form of a thing and its page. */
@OptIn(ExperimentalCoroutinesApi::class)
class BelongingViewModelsTest {

    @get:Rule
    val time = FixedTime()

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val things = FakeBelongingRepository()
    private val savedEntries = SavedEntries()
    private val useCase = BelongingUseCase(things, store.runner)

    private fun form() = BelongingFormViewModel(
        useCase, things, store.currencyRepository, CurrencyChooser(AddCurrencyUseCase(store.currencyRepository, store.runner), mockk()), savedEntries
    ).apply { now = { time.at("2026-03-15T10:00") } }

    private fun page() = BelongingViewModel(useCase, things, store.currencyRepository, savedEntries).apply { now = { time.at("2026-03-20T10:00") } }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun all() = things.observeAll().first()
    private suspend fun undoLast() = savedEntries.notice.value!!.undo!!.act()

    private fun add() {
        val form = form()
        form.start(null)
        dispatcher.scheduler.advanceUntilIdle()
        form.onNameChanged("Necklace")
        form.onKindChanged(BelongingKind.GOLD)
        form.onValueChanged("1200")
        form.onQuantityChanged("15.5")
        form.onUnitChanged("g")
        form.save()
        form.save()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(form.uiState.value.isSaved).isTrue()
    }

    @Test
    fun `a thing is saved with its value of today`() = runTest(dispatcher) {
        val empty = form()
        empty.start(null)
        advanceUntilIdle()
        empty.save()
        assertThat(empty.uiState.value.nameError).isEqualTo(uiText(R.string.error_worth_name))
        assertThat(empty.uiState.value.valueError).isEqualTo(uiText(R.string.error_amount_required))

        add()
        val saved = all().single()
        assertThat(saved.belonging.quantity!!.toPlainString()).isEqualTo("15.5")
        assertThat(saved.belonging.unit).isEqualTo("g")
        assertThat(saved.values.single().value.toPlainString()).isEqualTo("1200.00")
        assertThat(formatDay(saved.values.single().day)).isEqualTo("15 Mar 2026")
        assertThat(undoLast()).isTrue()
        assertThat(all()).isEmpty()
    }

    @Test
    fun `what was bought with a loan starts with its name and currency`() = runTest(dispatcher) {
        store.addCurrency("EUR", "0.5")
        val form = form()
        form.start(null, "Car", "EUR")
        advanceUntilIdle()
        assertThat(form.uiState.value.name).isEqualTo("Car")
        assertThat(form.uiState.value.currency.code).isEqualTo("EUR")
        assertThat(form.hasChanges.first()).isFalse()
    }

    @Test
    fun `editing leaves the values alone`() = runTest(dispatcher) {
        add()
        val before = all().single()
        val form = form()
        form.start(before.belonging.id)
        advanceUntilIdle()
        assertThat(form.uiState.value.quantity).isEqualTo("15.5")
        form.onQuantityChanged("")
        form.save()
        advanceUntilIdle()
        assertThat(all().single().belonging.quantity).isNull()
        assertThat(all().single().belonging.unit).isNull()
        assertThat(all().single().values).isEqualTo(before.values)
    }

    @Test
    fun `values come and go, and all of it can be undone`() = runTest(dispatcher) {
        add()
        val id = all().single().belonging.id
        val page = page()
        page.watch(id)
        advanceUntilIdle()
        page.startValue()
        page.onValueChanged("1300")
        page.onDatePicked(PickerDates.toPickerMillis(time.at("2026-03-21")))
        page.saveValue()
        assertThat(page.uiState.value.newValue!!.dateError).isEqualTo(uiText(R.string.error_loan_day))
        page.onDatePicked(PickerDates.toPickerMillis(time.at("2026-03-18")))
        page.saveValue()
        advanceUntilIdle()
        assertThat(page.uiState.value.newValue).isNull()
        assertThat(all().single().values.map { it.value.toInt() }).containsExactly(1200, 1300).inOrder()
        assertThat(undoLast()).isTrue()
        assertThat(all().single().values).hasSize(1)

        advanceUntilIdle()
        page.markGone()
        advanceUntilIdle()
        assertThat(all().single().values.last().value.signum()).isEqualTo(0)
        page.delete(all().single().values.last())
        advanceUntilIdle()
        assertThat(all().single().values).hasSize(1)

        page.delete()
        advanceUntilIdle()
        assertThat(page.uiState.value.isGone).isTrue()
        assertThat(undoLast()).isTrue()
        assertThat(all().single().values).hasSize(1)
    }
}
