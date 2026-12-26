package com.youssefsolh.personalwallet.presentation.entry

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.ReadReceipt
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.navigation.SharedReceipt
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionViewModel
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.finish
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import java.time.LocalDate

/** What becomes of a receipt on the form: from a photo, from a text that was shared, and from one that was pasted. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReceiptFormTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDays.number(System.currentTimeMillis())
    private val rubles = Wallet(id = "w", name = "Pocket", balance = BigDecimal.TEN, currency = "RUB", currencySymbol = "₽")
    private val euros = Wallet(id = "e", name = "Trip", balance = BigDecimal.TEN, currency = "EUR", currencySymbol = "€")

    private val viewModel = AddTransactionViewModel(
        addTransactionUseCase = mockk(),
        getCategoriesUseCase = mockk { coEvery { this@mockk(any()) } returns flowOf(emptyList<Category>()) },
        getAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(listOf(rubles, euros)) },
        getTransactionByIdUseCase = mockk(),
        updateTransactionUseCase = mockk(),
        getCategoryByIdUseCase = mockk(),
        getEntryHabitsUseCase = mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
        findDescriptionsUseCase = mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
        currencyRepository = mockk { every { getAllCurrencies() } returns flowOf(emptyList()) },
        savedEntries = SavedEntries(),
        sharedExpense = noSharing(),
        instalmentsUseCase = mockk(),
        debitCardRepository = FakeDebitCards()
    )
    private val state get() = viewModel.uiState.value

    /** A sale of three days ago for 1284.60 rubles. */
    private val code = "t=${dayText(today - 3)}T1807&s=1284.60&fn=1&i=1&fp=1&n=1"

    private fun dayText(day: Long): String = LocalDate.ofEpochDay(day).toString().replace("-", "")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        viewModel.finish()
        Dispatchers.resetMain()
        SharedReceipt.take()
    }

    private fun open(prepared: PreparedEntry? = null) {
        viewModel.start(prepared = prepared)
        dispatcher.scheduler.advanceUntilIdle()
    }

    /** It is read on another thread. */
    private fun waitUntil(isDone: AddTransactionUiState.() -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!state.isDone() && System.currentTimeMillis() < end) {
            dispatcher.scheduler.advanceUntilIdle()
            Thread.sleep(5)
        }
        assertThat(state.isDone()).isTrue()
    }

    private fun photograph(vararg codes: String) = viewModel.receipt.onPictureRead(PictureContents(codes.toList()))

    @Test
    fun `what is on a photo is only offered, taken over with one tap and taken back with another`() {
        open()
        val before = state
        photograph(code)
        waitUntil { receipt != null }
        assertThat(state.receiptOffer).isEqualTo(ReceiptOffer(BigDecimal("1284.60"), today - 3, isProven = true))
        assertThat(state.amount).isEmpty()

        viewModel.receipt.onTake()
        assertThat(state.amount).isEqualTo("1284.60")
        assertThat(LocalDays.number(state.timestamp)).isEqualTo(today - 3)
        assertThat(state.byHand.amount && state.byHand.date).isTrue()
        assertThat(state.receiptOffer).isNull()

        viewModel.receipt.onUndo()
        assertThat(state.amount).isEmpty()
        assertThat(state.timestamp).isEqualTo(before.timestamp)
        assertThat(state.byHand).isEqualTo(before.byHand)
        assertThat(state.receiptOffer).isNotNull()
    }

    @Test
    fun `nothing that the user has set is replaced`() {
        open()
        viewModel.onAmountChanged("5")
        photograph(code)
        waitUntil { receipt != null }
        assertThat(state.receiptOffer).isEqualTo(ReceiptOffer(null, today - 3, isProven = true))
        viewModel.receipt.onTake()
        assertThat(state.amount).isEqualTo("5")
        viewModel.receipt.onUndo()

        viewModel.onDatePicked((today - 1) * LocalDays.DAY_MILLIS)
        assertThat(state.receiptOffer).isNull()
        viewModel.receipt.onTake()
        assertThat(LocalDays.number(state.timestamp)).isEqualTo(today - 1)
        // An emptied field is open again
        viewModel.onAmountChanged("")
        assertThat(state.receiptOffer?.amount).isEqualTo(BigDecimal("1284.60"))
    }

    @Test
    fun `what was typed after taking over is not lost by undoing`() {
        open()
        photograph(code)
        waitUntil { receipt != null }
        viewModel.receipt.onTake()
        viewModel.onAmountChanged("1200")
        viewModel.receipt.onUndo()
        assertThat(state.amount).isEqualTo("1200")
    }

    @Test
    fun `nothing is offered in another currency, for income, or without a code that says something`() {
        open()
        photograph(code)
        waitUntil { receipt != null }
        viewModel.onWalletSelected(euros)
        assertThat(state.receiptOffer?.amount).isNull()
        viewModel.onWalletSelected(rubles)
        viewModel.onTypeSelected(TransactionType.INCOME)
        assertThat(state.receiptOffer).isNull()

        viewModel.onTypeSelected(TransactionType.EXPENSE)
        val shown = state.receipt
        photograph("https://example.com")
        dispatcher.scheduler.advanceUntilIdle()
        Thread.sleep(200)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(state.receipt).isEqualTo(shown)
    }

    @Test
    fun `a shared text fills in what is proven, and that is no change by the user`() {
        SharedReceipt.put("Shop\nBread 4.50\nMilk 8.00\nTOTAL 12.50")
        open(PreparedEntry(hasReceipt = true))
        waitUntil { amount.isNotEmpty() }
        assertThat(state.amount).isEqualTo("12.50")
        assertThat(runBlocking { viewModel.hasChanges.first() }).isFalse()
        assertThat(SharedReceipt.take()).isNull()
        viewModel.receipt.onUndo()
        assertThat(state.amount).isEmpty()
    }

    @Test
    fun `an amount that nothing proves is only offered`() {
        SharedReceipt.put("Shop\nTOTAL 12.50")
        open(PreparedEntry(hasReceipt = true))
        waitUntil { receipt != null }
        assertThat(state.amount).isEmpty()
        assertThat(state.receiptOffer).isEqualTo(ReceiptOffer(BigDecimal("12.50"), null, isProven = false))
    }

    @Test
    fun `when nothing is clear the form says so and stays empty`() {
        SharedReceipt.put("TOTAL 12.50\nTOTAL 13.50\nhttps://example.com")
        open(PreparedEntry(hasReceipt = true))
        waitUntil { message != null }
        assertThat(state.amount).isEmpty()
        assertThat(state.receipt).isNull()
    }

    @Test
    fun `a receipt that is pasted for a sentence is read as a receipt`() {
        open()
        viewModel.sentence.onOpen()
        viewModel.sentence.onReceiptPasted("Shop\nBread 4.50\nMilk 8.00\nTOTAL 12.50")
        waitUntil { amount.isNotEmpty() }
        assertThat(state.sentence).isNull()
        assertThat(state.amount).isEqualTo("12.50")
        assertThat(runBlocking { viewModel.hasChanges.first() }).isTrue()
    }

    @Test
    fun `a read receipt never goes into a form that edits or splits`() {
        val read = ReceiptOnForm(ReadReceipt(BigDecimal("12.50"), "RUB", true), isPicture = true)
        val form = AddTransactionUiState(allWallets = listOf(rubles), sourceWalletId = "w", receipt = read)
        assertThat(form.receiptOffer).isNotNull()
        assertThat(form.copy(isEditMode = true).receiptOffer).isNull()
        assertThat(form.copy(isEditMode = true).receiptContext()).isNull()
        assertThat(form.copy(type = TransactionType.TRANSFER).receiptOffer).isNull()
    }
}
