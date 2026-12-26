package com.youssefsolh.personalwallet.presentation.loans

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.loans.LoanProblem
import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.loans.ObserveLoansUseCase
import com.youssefsolh.personalwallet.domain.loans.PaymentSplit
import com.youssefsolh.personalwallet.domain.loans.terms
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.worth.CurrencyChooser
import com.youssefsolh.personalwallet.testutil.FakeBelongingRepository
import com.youssefsolh.personalwallet.testutil.FakeLoanRepository
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import io.mockk.mockk
import io.mockk.verify
import java.math.BigDecimal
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The form of a loan, its page, and the form for a payment. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LoanViewModelsTest {

    @get:Rule
    val time = FixedTime()

    @get:Rule
    val shownAmounts = ShownAmounts()

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val loans = FakeLoanRepository()
    private val things = FakeBelongingRepository()
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val savedEntries = SavedEntries()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val useCase = LoanUseCase(
        loans, store.recurringRepository, store.walletRepository, store.currencyRepository, store.transactionRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        DeleteTransactionUseCase(store.transactionRepository, updater, store.runner),
        UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner), store.runner
    )
    private val observe = ObserveLoansUseCase(loans, store.recurringRepository, store.currencyRepository, store.walletRepository)
    private val moment get() = time.at("2026-01-15T10:00")

    private fun formViewModel(handle: SavedStateHandle = SavedStateHandle()) = LoanFormViewModel(
        useCase, observe, store.walletRepository, store.currencyRepository, store.recurringRepository,
        CurrencyChooser(AddCurrencyUseCase(store.currencyRepository, store.runner), mockk()), savedEntries, handle
    ).apply { now = { moment } }

    private fun pageViewModel() = LoanViewModel(useCase, observe, things, savedEntries).apply { now = { moment } }
    private fun paymentViewModel(at: String = "2026-01-31T10:00", handle: SavedStateHandle = SavedStateHandle()) =
        LoanPaymentViewModel(useCase, observe, store.walletRepository, notifier, savedEntries, handle).apply { now = { time.at(at) } }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("bank", "5000")
        store.addWallet("euros", "100", "EUR")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun LoanFormViewModel.fillIn() {
        onNameChanged("Car")
        onOwedChanged("1000")
        onRateChanged("12")
        onCountChanged("6")
        onDuePicked(PickerDates.toPickerMillis(time.at("2026-01-31")))
        onWalletSelected(store.wallets.getValue("bank"))
    }

    private suspend fun undoLast() = savedEntries.notice.value!!.undo!!.act()

    @Test
    fun `the form works out what is missing, saves, and can be undone`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.payingWallets.map { it.id }).containsExactly("bank")
        viewModel.fillIn()
        val preview = viewModel.uiState.value.preview!!
        assertThat(preview.plan!!.steps.first().total.toPlainString()).isEqualTo("172.55")
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        val item = loans.observeAll().first().single()
        assertThat(state.savedId).isEqualTo(item.loan.id)
        assertThat(item.loan.payment.toPlainString()).isEqualTo("172.55")
        assertThat(store.recurring.values.single().fromWalletId).isEqualTo("bank")
        assertThat(undoLast()).isTrue()
        assertThat(loans.observeAll().first()).isEmpty()
        assertThat(store.recurring).isEmpty()
        assertThat(undoLast()).isFalse()
    }

    @Test
    fun `the form says what is wrong next to the field it is about`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.save()
        with(viewModel.uiState.value) {
            assertThat(nameError).isEqualTo(uiText(R.string.error_loan_name))
            assertThat(owedError).isEqualTo(uiText(R.string.error_amount_required))
            assertThat(dueError).isEqualTo(uiText(R.string.error_loan_due))
        }
        viewModel.fillIn()
        viewModel.onCountChanged("")
        viewModel.save()
        assertThat(viewModel.uiState.value.termsError).isEqualTo(uiText(R.string.error_loan_two_of_three))
        viewModel.onPaymentChanged("9.99")
        assertThat(viewModel.uiState.value.preview!!.problem).isEqualTo(LoanProblem.PAYMENT_BELOW_INTEREST)
        viewModel.save()
        assertThat(viewModel.uiState.value.termsError).isEqualTo(uiText(R.string.error_loan_below_interest))
        viewModel.onKindChanged(LoanKind.EQUAL_PRINCIPAL)
        viewModel.save()
        assertThat(viewModel.uiState.value.countError).isEqualTo(uiText(R.string.error_loan_count))
        assertThat(viewModel.uiState.value.termsError).isNull()
        advanceUntilIdle()
        assertThat(loans.observeAll().first()).isEmpty()
    }

    @Test
    fun `without a rate the app estimates it, and zero is a rate too`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.fillIn()
        viewModel.onRateChanged("")
        viewModel.onPaymentChanged("172.55")
        with(viewModel.uiState.value.preview!!.terms!!) {
            assertThat(isRateEstimated).isTrue()
            assertThat(ratePerYear.toDouble()).isWithin(0.02).of(12.0)
        }
        viewModel.onRateChanged("0")
        assertThat(viewModel.uiState.value.preview!!.plan!!.interest.signum()).isEqualTo(0)
    }

    @Test
    fun `another currency takes the wallet away, and comes into the app with the loan`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.fillIn()
        viewModel.onCurrencyChosen(CurrencyCatalog.find("CHF")!!)
        assertThat(viewModel.uiState.value.wallet).isNull()
        viewModel.save()
        advanceUntilIdle()
        assertThat(store.currencies.keys).contains("CHF")
        assertThat(loans.observeAll().first().single().loan.currency).isEqualTo("CHF")
        assertThat(store.recurring).isEmpty()
    }

    @Test
    fun `a payment that was entered before is pointed out`() = runTest(dispatcher) {
        store.recurring["old"] = RecurringTransaction(
            id = "old", amount = BigDecimal(170), type = TransactionType.EXPENSE, description = "Car payment", categoryId = DefaultCategories.LOANS,
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = moment
        )
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.existingPayment).isEqualTo("Car payment")
    }

    private suspend fun loan(): String {
        val viewModel = formViewModel()
        viewModel.start(null)
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.fillIn()
        viewModel.save()
        dispatcher.scheduler.advanceUntilIdle()
        return loans.observeAll().first().single().loan.id
    }

    @Test
    fun `an untouched form keeps the terms exactly`() = runTest(dispatcher) {
        val id = loan()
        val before = loans.getById(id)!!.loan
        val viewModel = formViewModel()
        viewModel.start(id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.count).isEqualTo("6")
        viewModel.onNameChanged("Red car")
        viewModel.save()
        advanceUntilIdle()
        val after = loans.getById(id)!!.loan
        assertThat(after.copy(updatedAt = 0)).isEqualTo(before.copy(name = "Red car", updatedAt = 0))
        assertThat(store.recurring.values.single().description).isEqualTo("Red car")
    }

    @Test
    fun `the payment that is due is filled in, and the bank knows better`() = runTest(dispatcher) {
        val id = loan()
        val viewModel = paymentViewModel()
        viewModel.start(id, isExtra = false)
        advanceUntilIdle()
        with(viewModel.uiState.value) {
            assertThat(listOf(amount, interest)).containsExactly("172.55", "10.00").inOrder()
            assertThat(leftAfter!!.toPlainString()).isEqualTo("837.45")
        }
        viewModel.onInterestChanged("200")
        viewModel.save()
        assertThat(viewModel.uiState.value.interestError).isEqualTo(uiText(R.string.error_loan_interest_above))
        viewModel.onInterestChanged("12.55")
        viewModel.onDatePicked(PickerDates.toPickerMillis(time.at("2026-02-01")))
        viewModel.save()
        assertThat(viewModel.uiState.value.dateError).isEqualTo(uiText(R.string.error_loan_day))
        viewModel.onDatePicked(PickerDates.toPickerMillis(time.at("2026-01-30")))
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(loans.getById(id)!!.owed.toPlainString()).isEqualTo("840.00")
        assertThat(store.balanceOf("bank").toPlainString()).isEqualTo("4827.45")
        verify { notifier.removeBill(store.recurring.keys.single()) }
        assertThat(undoLast()).isTrue()
        assertThat(store.balanceOf("bank").toPlainString()).isEqualTo("5000.00")
    }

    @Test
    fun `a payment form that comes back after its date was answered pays nothing`() = runTest(dispatcher) {
        val id = loan()
        val handle = SavedStateHandle()
        val opened = paymentViewModel(handle = handle)
        opened.start(id, isExtra = false)
        advanceUntilIdle()
        assertThat(opened.uiState.value.dueDay).isEqualTo(loans.getById(id)!!.loan.firstDueDay)
        opened.onAmountChanged("180")
        val untouched = SavedStateHandle()
        paymentViewModel(handle = untouched).start(id, isExtra = false)
        advanceUntilIdle()
        val extra = SavedStateHandle()
        paymentViewModel(handle = extra).apply { start(id, isExtra = true) }.also { advanceUntilIdle() }.onAmountChanged("50")

        // Without an answer in between, the form goes on where it was
        val same = paymentViewModel(handle = handle.afterProcessDeath())
        same.start(id, isExtra = false)
        advanceUntilIdle()
        assertThat(same.uiState.value.isAnswered).isFalse()
        assertThat(same.uiState.value.amount).isEqualTo("180")

        useCase.pay(id, PaymentSplit(BigDecimal("162.55"), BigDecimal("10.00")), 20_484, "bank", time.at("2026-01-31T10:00")).getOrThrow()
        // It is the same when Android closes the app once more
        for (last in listOf(handle.afterProcessDeath(), untouched.afterProcessDeath(), handle.afterProcessDeath().also { paymentViewModel(handle = it).start(id, isExtra = false) }.afterProcessDeath())) {
            val restored = paymentViewModel(handle = last)
            restored.start(id, isExtra = false)
            advanceUntilIdle()
            assertThat(restored.uiState.value.isAnswered).isTrue()
            restored.save()
            advanceUntilIdle()
        }
        assertThat(loans.getById(id)!!.payments).hasSize(1)

        val more = paymentViewModel(handle = extra.afterProcessDeath())
        more.start(id, isExtra = true)
        advanceUntilIdle()
        more.save()
        advanceUntilIdle()
        assertThat(loans.getById(id)!!.payments.map { it.extra.toInt() }).containsExactly(0, 50)
    }

    @Test
    fun `a number of payments that was typed before one was answered is one less when the form comes back`() = runTest(dispatcher) {
        val id = loan()
        val handle = SavedStateHandle()
        val opened = formViewModel(handle)
        opened.start(id)
        advanceUntilIdle()
        opened.onCountChanged("5")
        opened.onPaymentChanged("")
        useCase.pay(id, PaymentSplit(BigDecimal("162.55"), BigDecimal("10.00")), 20_484, "bank", time.at("2026-01-31T10:00")).getOrThrow()

        val restored = formViewModel(handle.afterProcessDeath())
        restored.start(id)
        advanceUntilIdle()
        assertThat(restored.uiState.value.count).isEqualTo("4")
        restored.save()
        advanceUntilIdle()
        assertThat(loans.getById(id)!!.loan.numberOfPayments).isEqualTo(5)
        assertThat(loans.getById(id)!!.terms.paymentsLeft).isEqualTo(4)
    }

    @Test
    fun `an extra payment starts empty, and is never more than is owed`() = runTest(dispatcher) {
        val id = loan()
        val viewModel = paymentViewModel()
        viewModel.start(id, isExtra = true)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.amount).isEmpty()
        assertThat(viewModel.uiState.value.asksForInterest).isFalse()
        viewModel.onAmountChanged("1000.01")
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(uiText(R.string.error_payment_too_large))
        viewModel.onAmountChanged("400")
        viewModel.onWalletSelected(null)
        viewModel.save()
        advanceUntilIdle()
        assertThat(loans.getById(id)!!.payments.single().extra.toInt()).isEqualTo(400)
        assertThat(store.transactions).isEmpty()
    }

    @Test
    fun `the page says what more would change, corrects, and closes after a deletion`() = runTest(dispatcher) {
        val id = loan()
        val viewModel = pageViewModel()
        viewModel.watch(id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.effect).isNull()
        viewModel.onExtraEachChanged("200")
        assertThat(viewModel.uiState.value.effect!!.paymentsFewer).isEqualTo(3)
        viewModel.onExtraEachChanged("")
        assertThat(viewModel.uiState.value.effect).isNull()

        viewModel.startCorrecting()
        assertThat(viewModel.uiState.value.correction!!.text).isEqualTo("1000.00")
        viewModel.onCorrectionChanged("x")
        viewModel.correct()
        assertThat(viewModel.uiState.value.correction!!.error).isNotNull()
        viewModel.onCorrectionChanged("990.5")
        viewModel.correct()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.correction).isNull()
        assertThat(viewModel.uiState.value.loan!!.standing.owed.toPlainString()).isEqualTo("990.50")

        viewModel.delete()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isGone).isTrue()
        assertThat(undoLast()).isTrue()
        assertThat(loans.getById(id)!!.owed.toPlainString()).isEqualTo("990.50")
    }

    @Test
    fun `a correction starts with an empty field while amounts are hidden`() = runTest(dispatcher) {
        val viewModel = pageViewModel()
        viewModel.watch(loan())
        advanceUntilIdle()
        areAmountsHidden = true
        viewModel.startCorrecting()
        assertThat(viewModel.uiState.value.correction).isEqualTo(Correction(text = "", atFirst = ""))
    }

    @Test
    fun `a payment that was answered below a dialog or a form is not taken back by it`() = runTest(dispatcher) {
        val id = loan()
        val page = pageViewModel()
        page.watch(id)
        val payment = paymentViewModel()
        payment.start(id, isExtra = false)
        val form = formViewModel()
        form.start(id)
        advanceUntilIdle()
        page.startCorrecting()
        useCase.pay(id, PaymentSplit(BigDecimal("162.55"), BigDecimal("10.00")), 20_484, "bank", time.at("2026-01-31T10:00")).getOrThrow()

        page.correct()
        payment.save()
        form.onNoteChanged("Red")
        form.save()
        advanceUntilIdle()
        assertThat(page.uiState.value.correction).isNull()
        assertThat(payment.uiState.value.isSaved).isTrue()
        val item = loans.getById(id)!!
        assertThat(item.payments).hasSize(1)
        assertThat(item.owed.toPlainString()).isEqualTo("837.45")
        assertThat(item.loan.note).isEqualTo("Red")
        assertThat(item.terms.paymentsLeft).isEqualTo(5)
        assertThat(store.recurring.values.single().nextIndex).isEqualTo(1)
    }

    @Test
    fun `a form without its deleted wallet puts the loan right`() = runTest(dispatcher) {
        val id = loan()
        store.walletRepository.deleteWallet("bank")
        val form = formViewModel()
        form.start(id)
        advanceUntilIdle()
        assertThat(form.uiState.value.wallet).isNull()
        form.save()
        advanceUntilIdle()
        assertThat(loans.getById(id)!!.loan.walletId).isNull()
        assertThat(store.recurring).isEmpty()
    }

    @Test
    fun `what was bought with a new loan is asked for until it is there`() = runTest(dispatcher) {
        val id = loan()
        val viewModel = pageViewModel()
        viewModel.watch(id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.offersThing).isTrue()
        things.insert(Belonging("car", "car ", BelongingKind.CAR, "USD"))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.offersThing).isFalse()
        things.update(Belonging("car", "Bike", BelongingKind.OTHER, "USD"))
        useCase.payExtra(id, BigDecimal(1), 20_500, null, moment).getOrThrow()
        advanceUntilIdle()
        // Somebody who has got that far without it does not want it
        assertThat(viewModel.uiState.value.offersThing).isFalse()
    }

    @Test
    fun `a bill of a loan is told from every other one`() = runTest(dispatcher) {
        val id = loan()
        val ofLoan = LoanOfRuleViewModel(loans).apply { find(store.recurring.keys.single()) }
        val other = LoanOfRuleViewModel(loans).apply { find("rent") }
        advanceUntilIdle()
        assertThat(ofLoan.loan.value).isEqualTo(LoanOfRule(id))
        assertThat(other.loan.value).isEqualTo(LoanOfRule(null))
    }
}
