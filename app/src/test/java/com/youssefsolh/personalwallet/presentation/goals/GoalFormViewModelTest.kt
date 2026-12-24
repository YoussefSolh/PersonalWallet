package com.youssefsolh.personalwallet.presentation.goals

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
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
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
class GoalFormViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val data = GoalTestData()
    private val store = data.store
    private val getOnlineRate: GetOnlineRateUseCase = mockk()
    private val viewModel by lazy(::newViewModel)

    private fun newViewModel() = GoalFormViewModel(
        store.walletRepository, store.transactionRepository, store.currencyRepository, data.goals, data.addCurrency, getOnlineRate,
        data.getPeriods
    )
    private val state get() = viewModel.uiState.value

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    /** What a date picker gives for the day that is so many days from now. */
    private fun picked(days: Int): Long = PickerDates.toPickerMillis(System.currentTimeMillis() + days * GoalTestData.DAY)

    /** A currency that the app has, as the list of all currencies gives it. */
    private fun ofApp(code: String) = CurrencyCatalog.describe(store.currencies.getValue(code))

    private fun created() = store.wallets.values.single()

    @Test
    fun `a goal needs no more than a name and an amount`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.currency?.code).isEqualTo("USD")
        viewModel.onNameChanged("  Holiday ")
        viewModel.onTargetChanged("1200")
        assertThat(state.preview).isNull()
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        with(created()) {
            assertThat(state.savedId).isEqualTo(id)
            assertThat(name).isEqualTo("🎯 Holiday")
            assertThat(goalAmount).isEqualTo(BigDecimal("1200.00"))
            assertThat(goalDate).isNull()
            assertThat(balance.signum()).isEqualTo(0)
        }
    }

    @Test
    fun `everything that was filled in is saved`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onSymbolChosen("🏖️")
        viewModel.onNameChanged("Holiday")
        viewModel.onTargetChanged("1200,50")
        viewModel.onCurrencyChosen(ofApp("EUR"))
        viewModel.onDatePicked(picked(400))
        viewModel.onAlreadySavedChanged("200")
        viewModel.save()
        advanceUntilIdle()

        with(created()) {
            assertThat(name).isEqualTo("🏖️ Holiday")
            assertThat(currency).isEqualTo("EUR")
            assertThat(goalAmount).isEqualTo(BigDecimal("1200.50"))
            // Until the end of that day
            assertThat(goalDate).isEqualTo(PickerDates.endOfDay(picked(400)))
            assertThat(balance).isEqualTo(BigDecimal("200.00"))
        }
        assertThat(data.check().getOrThrow()).isEmpty()
    }

    @Test
    fun `what it takes is counted in the months of the user`() = runTest(testDispatcher) {
        // In a month that starts today something can be saved, in one that ends today no more
        for ((startsIn, isPartNow) in listOf(0 to true, 1 to false)) {
            val start = Calendar.getInstance().apply { add(Calendar.DATE, startsIn) }
            data.periodSettings.setMonthStartDay(start.get(Calendar.DAY_OF_MONTH))
            val form = newViewModel()
            form.start(null)
            advanceUntilIdle()
            form.onTargetChanged("1200")
            form.onDatePicked(picked(400))
            assertThat(form.uiState.value.preview!!.leftNow != null).isEqualTo(isPartNow)
        }
    }

    @Test
    fun `every problem is shown next to its field`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onNameChanged("   ")
        viewModel.onTargetChanged("0")
        viewModel.onDatePicked(picked(0))
        viewModel.onAlreadySavedChanged("abc")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.nameError).isEqualTo(UiText.Resource(R.string.error_goal_name))
        assertThat(state.targetError).isEqualTo(UiText.Resource(R.string.error_amount_not_positive))
        assertThat(state.dateError).isEqualTo(UiText.Resource(R.string.error_goal_date))
        assertThat(state.alreadySavedError).isNotNull()
        assertThat(store.wallets).isEmpty()

        viewModel.onNameChanged("Car")
        viewModel.onTargetChanged("5")
        viewModel.onDatePicked(picked(1))
        viewModel.onAlreadySavedChanged("")
        assertThat(state.hasErrors).isFalse()
        viewModel.save()
        advanceUntilIdle()
        assertThat(store.wallets).hasSize(1)
    }

    @Test
    fun `the form says what the amount and the date come to`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onTargetChanged("1200")
        viewModel.onDatePicked(picked(400))
        val whole = state.preview!!
        assertThat(whole.stepsLeft).isAtLeast(12)
        viewModel.onAlreadySavedChanged("600")
        assertThat(state.preview!!.part).isLessThan(whole.part)
        viewModel.onDatePicked(null)
        assertThat(state.preview).isNull()
        assertThat(state.date).isNull()
    }

    @Test
    fun `typing takes over an emoji and nothing else`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.symbol).isEqualTo(GoalLabel.DEFAULT_SYMBOL)
        // The field held the target already, so the new one comes behind it
        viewModel.onSymbolTyped("🎯👨‍👩‍👧‍👦")
        assertThat(state.symbol).isEqualTo("👨‍👩‍👧‍👦")
        viewModel.onSymbolTyped("👨‍👩‍👧‍👦a")
        assertThat(state.symbol).isEqualTo("👨‍👩‍👧‍👦")
        viewModel.onSymbolTyped("")
        assertThat(state.symbol).isEqualTo("👨‍👩‍👧‍👦")
    }

    @Test
    fun `a long name is cut, but never through an emoji`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onNameChanged("a".repeat(500))
        assertThat(state.name).hasLength(GoalLabel.MAX_NAME_LENGTH)
        assertThat(state.nameError).isEqualTo(UiText.Resource(R.string.error_text_too_long, listOf(GoalLabel.MAX_NAME_LENGTH)))
        viewModel.onNameChanged("a".repeat(GoalLabel.MAX_NAME_LENGTH - 1) + "🎯")
        assertThat(state.name).isEqualTo("a".repeat(GoalLabel.MAX_NAME_LENGTH - 1))
    }

    @Test
    fun `editing starts from the goal and changes only what was changed`() = runTest(testDispatcher) {
        // More decimals than the currency has now, and a date that has passed
        data.goal("Trip", saved = "10.005", target = "1200.505", date = 5L, currency = "EUR", created = 3L)
        viewModel.start("Trip")
        advanceUntilIdle()

        assertThat(state.isEditMode).isTrue()
        assertThat(state.symbol).isEqualTo("🏖️")
        assertThat(state.name).isEqualTo("Trip")
        assertThat(state.target).isEqualTo("1200.505")
        assertThat(state.alreadySaved).isEqualTo("10.005")
        assertThat(state.currencyCode).isEqualTo("EUR")
        assertThat(state.isCurrencyLocked).isFalse()

        viewModel.onNameChanged("Journey")
        viewModel.save()
        advanceUntilIdle()

        with(store.wallets.getValue("Trip")) {
            assertThat(state.savedId).isEqualTo("Trip")
            assertThat(name).isEqualTo("🏖️ Journey")
            assertThat(balance).isEqualTo(BigDecimal("10.005"))
            assertThat(openingBalance).isEqualTo(BigDecimal("10.005"))
            assertThat(goalAmount).isEqualTo(BigDecimal("1200.505"))
            assertThat(goalDate).isEqualTo(5L)
            assertThat(createdAt).isEqualTo(3L)
        }
    }

    @Test
    fun `an amount has as many decimals as its currency`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onNameChanged("Trip")
        viewModel.onCurrencyChosen(ofApp("KWD"))
        viewModel.onTargetChanged("10.125")
        viewModel.onAlreadySavedChanged("0.5")
        assertThat(state.hasErrors).isFalse()
        // The amounts stay as they were typed, and are looked at again
        viewModel.onCurrencyChosen(ofApp("JPY"))
        viewModel.save()
        assertThat((state.targetError as UiText.Resource).id).isEqualTo(R.string.error_amount_whole_only)
        assertThat((state.alreadySavedError as UiText.Resource).id).isEqualTo(R.string.error_amount_whole_only)

        viewModel.onCurrencyChosen(ofApp("KWD"))
        viewModel.save()
        advanceUntilIdle()
        assertThat(created().goalAmount).isEqualTo(BigDecimal("10.125"))
        assertThat(created().balance).isEqualTo(BigDecimal("0.500"))
    }

    @Test
    fun `a currency that is new to the app is added together with the goal`() = runTest(testDispatcher) {
        coEvery { getOnlineRate("CHF") } returns Result.success(BigDecimal("0.81"))
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onNameChanged("Trip")
        viewModel.onTargetChanged("500")
        viewModel.onCurrencyChosen(CurrencyCatalog.find("CHF")!!)
        assertThat(state.currency?.code).isEqualTo("CHF")
        assertThat(state.defaultCurrencyCode).isEqualTo("USD")
        viewModel.onRateChanged("0")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.newCurrency?.rate?.error).isEqualTo(UiText.Resource(R.string.error_rate_not_positive))
        assertThat(store.wallets).isEmpty()
        assertThat(store.currencies).doesNotContainKey("CHF")

        viewModel.fetchRate()
        advanceUntilIdle()
        assertThat(state.newCurrency?.rate?.text).isEqualTo("0.81")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.savedId).isEqualTo(created().id)
        assertThat(created().currency).isEqualTo("CHF")
        assertThat(store.currencies.getValue("CHF").exchangeRateToDefault).isEqualTo(BigDecimal("0.81"))
    }

    @Test
    fun `a new currency needs no rate, and is left alone when another one is chosen`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onNameChanged("Trip")
        viewModel.onTargetChanged("500")
        viewModel.onCurrencyChosen(CurrencyCatalog.find("CHF")!!)
        viewModel.onCurrencyChosen(ofApp("EUR"))
        assertThat(state.newCurrency).isNull()
        viewModel.onCurrencyChosen(CurrencyCatalog.find("SEK")!!)
        viewModel.save()
        advanceUntilIdle()

        assertThat(store.currencies).doesNotContainKey("CHF")
        assertThat(store.currencies.getValue("SEK").hasRate).isFalse()
        assertThat(created().currency).isEqualTo("SEK")
        assertThat(data.observe().first().leftOut.map { it.name }).containsExactly("Trip")
    }

    @Test
    fun `what was there at the start can be corrected, also to nothing`() = runTest(testDispatcher) {
        data.everyday("cash", "100")
        data.goal("Trip", saved = "50")
        data.goals.putAside("Trip", "cash", BigDecimal("20")).getOrThrow()
        viewModel.start("Trip")
        advanceUntilIdle()
        assertThat(state.isCurrencyLocked).isTrue()
        assertThat(state.alreadySaved).isEqualTo("50.00")
        viewModel.onAlreadySavedChanged("")
        viewModel.save()
        advanceUntilIdle()

        assertThat(data.balance("Trip").compareTo(BigDecimal("20"))).isEqualTo(0)
        assertThat(data.check().getOrThrow()).isEmpty()
    }

    @Test
    fun `a goal that is gone, or finished, can't be edited`() = runTest(testDispatcher) {
        data.goal("Trip")
        data.goals.finish("Trip", null).getOrThrow()
        viewModel.start("Trip")
        advanceUntilIdle()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_goal_not_found))
    }

    @Test
    fun `a failed save says so and keeps the form`() = runTest(testDispatcher) {
        data.goal("Trip")
        viewModel.start("Trip")
        advanceUntilIdle()
        viewModel.onNameChanged("Journey")
        store.failNextWalletUpdate = true
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.goal_save_failed))
        assertThat(state.savedId).isNull()
        assertThat(state.isSaving).isFalse()
        assertThat(state.name).isEqualTo("Journey")
        viewModel.clearMessage()
        assertThat(state.message).isNull()
    }
}
