package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentViewModel
import com.youssefsolh.personalwallet.presentation.people.PersonViewModel
import com.youssefsolh.personalwallet.presentation.people.RecordedPayments
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/**
 * Every form of the app: what the user has entered is never lost without a word, and nobody is
 * asked about a form that was only opened. On Robolectric for its Bundle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class UnsavedChangesTest {

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    /**
     * Opens a form, fills in something with [change], takes that back by hand with [takeBack], and
     * saves. [held] is what is on the form. Android closes the app in between, twice.
     */
    private fun <V : ViewModel> check(
        open: (SavedStateHandle) -> V,
        hasChanges: V.() -> Flow<Boolean>,
        held: V.() -> List<Any?>,
        change: V.() -> Unit,
        takeBack: V.() -> Unit,
        save: V.() -> Unit
    ) {
        fun V.asks(): Boolean = runBlocking { hasChanges().first() }
        val handle = SavedStateHandle()
        val form = open(handle)
        val atFirst = form.held()
        assertWithMessage("asks about a form that was only opened").that(form.asks()).isFalse()
        assertWithMessage("the same after a break").that(open(handle.afterProcessDeath()).asks()).isFalse()

        form.change()
        assertWithMessage("asks before something is lost").that(form.asks()).isTrue()
        val back = open(handle.afterProcessDeath())
        assertThat(back.held()).isEqualTo(form.held())
        assertThat(back.held()).isNotEqualTo(atFirst)
        assertWithMessage("the same after a break").that(back.asks()).isTrue()

        back.takeBack()
        assertThat(back.held()).isEqualTo(atFirst)
        assertWithMessage("asks although everything is as it was").that(back.asks()).isFalse()

        form.save()
        assertWithMessage("asks after saving").that(form.asks()).isFalse()
    }

    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("100"))
    private val bank = Wallet(id = "bank", name = "Bank", balance = BigDecimal("1000"))
    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val food = Category(id = "food", name = "Food", icon = "x", color = "#000000", type = TransactionType.EXPENSE)

    private val getWallets: GetAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(listOf(cash, bank)) }
    private val getCategories: GetCategoriesUseCase = mockk { coEvery { this@mockk(any()) } returns flowOf(listOf(food)) }
    private val currencies: CurrencyRepository = mockk {
        every { getAllCurrencies() } returns flowOf(listOf(usd))
        coEvery { getDefaultCurrencySync() } returns usd
    }

    private fun openTransfer(handle: SavedStateHandle) = TransferViewModel(
        addTransactionUseCase = mockk { coEvery { this@mockk(any(), any()) } returns Result.success(Unit) },
        getAllWalletsUseCase = getWallets,
        currencyRepository = currencies,
        savedState = handle
    ).apply { start("cash") }

    @Test
    fun `the form for a transfer`() = check(
        open = ::openTransfer,
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(fromWallet, toWallet, amount, received, fee, description, isDebt) } },
        change = {
            onAmountChanged("25")
            onFeeChanged("1.50")
            onDescriptionChanged("For the trip")
            onDebtToggled(true)
        },
        takeBack = {
            onAmountChanged("")
            onFeeChanged("")
            onDescriptionChanged("")
            onDebtToggled(false)
        },
        save = {
            onToWalletSelected(bank)
            save()
        }
    )

    @Test
    fun `a wallet that was chosen counts as well`() {
        val form = openTransfer(SavedStateHandle())
        form.onToWalletSelected(bank)
        assertThat(runBlocking { form.hasChanges.first() }).isTrue()
    }

    private val rent = RecurringTransaction(
        id = "r", amount = BigDecimal("500.00"), type = TransactionType.EXPENSE, description = "Flat", categoryId = "food",
        fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 1_000L
    )
    private var storedRule = rent

    private fun openRecurring(handle: SavedStateHandle, ruleId: String?): EditRecurringViewModel {
        val rules: RecurringTransactionRepository = mockk { coEvery { getById("r") } answers { storedRule } }
        return EditRecurringViewModel(
            recurringRepository = rules,
            getCategoriesUseCase = getCategories,
            getAllWalletsUseCase = getWallets,
            saveRecurringTransactionUseCase = mockk {
                coEvery { create(any(), any(), any()) } returns Result.success(Unit)
                coEvery { update(any(), any(), any(), any()) } returns Result.success(Unit)
            },
            addDueTransactionsUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(0) },
            reminderStore = FakeReminderStore(),
            savedState = handle
        ).apply { start(ruleId) }
    }

    @Test
    fun `the form for a new recurring transaction`() = check(
        open = { openRecurring(it, ruleId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(type, amount, description, wallet, frequency, asksFirst, endDate, times) } },
        change = {
            onAmountChanged("500")
            onTimesChanged("12")
            onDescriptionChanged("Flat")
            onFrequencySelected(RecurrenceFrequency.YEARLY)
            onAsksFirstChanged(true)
        },
        takeBack = {
            onAmountChanged("")
            onTimesChanged("")
            onDescriptionChanged("")
            onFrequencySelected(RecurrenceFrequency.MONTHLY)
            onAsksFirstChanged(false)
        },
        save = {
            onCategorySelected(food)
            save()
        }
    )

    @Test
    fun `the form for a recurring transaction that exists`() = check(
        open = { openRecurring(it, ruleId = "r") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(amount, description, wallet, categoryId, nextDate, isPaused) } },
        change = {
            onAmountChanged("520.00")
            onPausedChanged(true)
        },
        takeBack = {
            onAmountChanged("500.00")
            onPausedChanged(false)
        },
        save = { save() }
    )

    /** The app has added the rent of this month while it was closed. Going back to the old date would add it once more. */
    @Test
    fun `a break does not take back what the app has done in the meantime`() {
        val handle = SavedStateHandle()
        openRecurring(handle, "r").onAmountChanged("520.00")
        storedRule = rent.copy(nextIndex = 1)
        val back = openRecurring(handle.afterProcessDeath(), "r").uiState.value
        assertThat(back.amount).isEqualTo("520.00")
        assertThat(back.nextDate).isEqualTo(storedRule.nextDate)
    }

    private val lent = PersonDebtWithPayments(
        PersonDebt(
            id = "d", person = "Sam", direction = DebtDirection.LENT, amount = BigDecimal("60.00"), currency = "USD",
            description = "Tickets", date = 1_000L
        ),
        payments = emptyList()
    )

    private fun openDebt(handle: SavedStateHandle, debtId: String?): EditPersonDebtViewModel {
        val debts: PersonDebtRepository = mockk { coEvery { getById("d") } returns lent }
        return EditPersonDebtViewModel(
            debtRepository = debts,
            currencyRepository = currencies,
            getAllWalletsUseCase = getWallets,
            personDebtUseCase = mockk {
                coEvery { add(any(), any()) } returns Result.success(Unit)
                coEvery { edit(any(), any(), any(), any()) } returns Result.success(Unit)
            },
            addCurrency = mockk(),
            getOnlineRate = mockk(),
            savedState = handle
        ).apply { start(debtId) }
    }

    @Test
    fun `the form for a new debt`() = check(
        open = { openDebt(it, debtId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(direction, person, amount, wallet, description, dueDate) } },
        change = {
            onDirectionSelected(DebtDirection.BORROWED)
            onPersonChanged("Sam")
            onAmountChanged("60")
            onWalletSelected(null)
            onDueDatePicked(0L)
        },
        takeBack = {
            onDirectionSelected(DebtDirection.LENT)
            onPersonChanged("")
            onAmountChanged("")
            onWalletSelected(cash)
            onDueDatePicked(null)
        },
        save = { save() }
    )

    @Test
    fun `the form for a debt that exists`() = check(
        open = { openDebt(it, debtId = "d") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(person, description, dueDate) } },
        change = { onDescriptionChanged("Concert tickets") },
        takeBack = { onDescriptionChanged("Tickets") },
        save = { save() }
    )

    private fun withLent(): PersonDebtRepository = mockk { coEvery { getAll() } returns flowOf(listOf(lent)) }

    @Test
    fun `the form for a payment that can go to several debts`() = check(
        open = { handle ->
            PersonPaymentViewModel(
                debtRepository = withLent(),
                currencyRepository = currencies,
                getAllWalletsUseCase = getWallets,
                personDebtUseCase = mockk { coEvery { addPayments(any(), any(), any()) } returns Result.success(emptyList()) },
                recordedPayments = RecordedPayments(),
                savedState = handle
            ).apply { start("Sam", settlesUp = false) }
        },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(side, amount, wallet) } },
        change = {
            onAmountChanged("20")
            onWalletSelected(bank)
        },
        takeBack = {
            onAmountChanged("60.00")
            onWalletSelected(null)
        },
        save = { save() }
    )

    @Test
    fun `the payment on the page of a debt`() = check(
        open = { handle ->
            PersonDebtViewModel(
                debtRepository = withLent(),
                currencyRepository = currencies,
                getAllWalletsUseCase = getWallets,
                personDebtUseCase = mockk { coEvery { addPayment(any(), any(), any(), any()) } returns Result.success(Unit) },
                savedState = handle
            ).apply {
                start("d")
                // After a break it is open already
                if (uiState.value.payment == null) startPayment()
            }
        },
        hasChanges = { hasPaymentChanges },
        held = { uiState.value.payment!!.run { listOf(amount, walletId) } },
        change = {
            onPaymentAmountChanged("20")
            onPaymentWalletSelected(cash)
        },
        takeBack = {
            onPaymentAmountChanged("60.00")
            onPaymentWalletSelected(null)
        },
        save = { savePayment() }
    )

    @Test
    fun `the name of a person`() = check(
        open = { handle ->
            PersonViewModel(
                debtRepository = withLent(),
                currencyRepository = currencies,
                attachmentRepository = mockk { every { observeRecordsWithPhotos() } returns flowOf(emptySet()) },
                personDebtUseCase = mockk { coEvery { rename(any(), any()) } returns Result.success(Unit) },
                recordedPayments = RecordedPayments(),
                savedState = handle
            ).apply {
                start("Sam")
                if (uiState.value.rename == null) startRenaming()
            }
        },
        hasChanges = { hasNewName },
        held = { listOf(uiState.value.rename?.text) },
        change = { onNewNameChanged("Samuel") },
        takeBack = { onNewNameChanged("Sam") },
        save = { saveName() }
    )
}
