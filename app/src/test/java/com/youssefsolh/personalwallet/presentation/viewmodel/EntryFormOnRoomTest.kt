package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import com.youssefsolh.personalwallet.testutil.finish
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/**
 * The form with the real rules and a real database behind it: what a transfer cost, and an amount that
 * the bank has and the wallet has not.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EntryFormOnRoomTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val savedEntries = SavedEntries()
    private val opened = mutableListOf<AddTransactionViewModel>()

    /** Cash starts with 100.00 and the bank with 1000.00. */
    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        room.setUp()
    }

    @After
    fun tearDown() {
        opened.forEach { it.finish() }
        Dispatchers.resetMain()
        room.close()
    }

    /** [open] says what the form is for. Not called "start", which would be the function of the view model below. */
    private fun form(saved: SavedStateHandle = SavedStateHandle(), open: AddTransactionViewModel.() -> Unit) = AddTransactionViewModel(
        room.add,
        GetCategoriesUseCase(room.categories),
        GetAllWalletsUseCase(room.wallets),
        GetTransactionByIdUseCase(room.transactions),
        room.update,
        GetCategoryByIdUseCase(room.categories),
        mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
        mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
        savedEntries,
        saved
    ).apply {
        opened += this
        open()
        waitFor { !it.isLoading && it.areWalletsLoaded }
    }

    private fun AddTransactionViewModel.waitFor(condition: (AddTransactionUiState) -> Boolean): AddTransactionUiState =
        runBlocking { withTimeout(10_000) { uiState.first(condition) } }

    private fun AddTransactionViewModel.saveIt() {
        save()
        waitFor { it.isSaved }
    }

    private val AddTransactionViewModel.wallets: Map<String, Wallet> get() = uiState.value.allWallets.associateBy { it.id }

    private suspend fun all() = room.transactions.getAllTransactions().first()

    private suspend fun fee() = all().singleOrNull { it.isTransferFee }

    private suspend fun undoLast() = room.undoSaved(savedEntries.notice.value!!.entry!!).getOrThrow()

    // What the bank has

    @Test
    fun `an amount that was found at the bank is on the form, and what is saved is ticked`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.EXPENSE, foundAmount = "12.50") }.apply {
            assertThat(uiState.value.amount).isEqualTo("12.50")
            assertThat(uiState.value.type).isEqualTo(TransactionType.EXPENSE)
            saveIt()
        }
        assertThat(all().single().isChecked).isTrue()
        room.assertBalances("bank" to "987.50", "cash" to "100.00")
    }

    @Test
    fun `in another wallet it was not found there`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.EXPENSE, foundAmount = "12.50") }.apply {
            onWalletSelected(wallets.getValue("cash"))
            saveIt()
        }
        assertThat(all().single().isChecked).isFalse()
        form { start(walletId = "bank") }.apply {
            onAmountChanged("1")
            saveIt()
        }
        assertThat(all().none { it.isChecked }).isTrue()
    }

    @Test
    fun `it is still known after Android has closed the app`() = runBlocking {
        val saved = SavedStateHandle()
        val open: AddTransactionViewModel.() -> Unit = { start(walletId = "bank", type = TransactionType.INCOME, foundAmount = "8.00") }
        form(saved, open).onDescriptionChanged("Interest")
        form(saved.afterProcessDeath(), open).apply {
            assertThat(uiState.value.description).isEqualTo("Interest")
            saveIt()
        }
        val interest = all().single()
        assertThat(interest.isChecked).isTrue()
        assertThat(interest.amount).isEqualTo(BigDecimal("8.00"))
    }

    // What a transfer cost

    @Test
    fun `a transfer with a fee is saved and undone as one`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.TRANSFER) }.apply {
            onAmountChanged("100")
            onFeeChanged("2.5")
            saveIt()
        }
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))
        room.assertBalances("bank" to "897.50", "cash" to "200.00")

        undoLast()
        assertThat(all()).isEmpty()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")
    }

    @Test
    fun `the fee is on the form again, can be changed and taken away, and all of it undone`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()

        form { start(transactionId = "moved") }.apply {
            assertThat(uiState.value.fee).isEqualTo("2.50")
            onFeeChanged("4")
            saveIt()
        }
        room.assertBalances("bank" to "896.00", "cash" to "200.00")
        undoLast()
        room.assertBalances("bank" to "897.50", "cash" to "200.00")

        form { start(transactionId = "moved") }.apply {
            onFeeChanged("")
            saveIt()
        }
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "900.00", "cash" to "200.00")
        undoLast()
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
    }

    @Test
    fun `editing a fee opens its transfer`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()
        val fee = fee()!!
        form { start(transactionId = fee.id) }.apply {
            assertThat(uiState.value.type).isEqualTo(TransactionType.TRANSFER)
            assertThat(uiState.value.recordId).isEqualTo("moved")
            assertThat(uiState.value.amount).isEqualTo("100.00")
            onDescriptionChanged("For the market")
            saveIt()
        }
        assertThat(room.stored("moved").description).isEqualTo("For the market")
        assertThat(room.stored(fee.id).description).isEmpty()

        // Without its transfer it is an expense like any other
        room.transactions.updateTransaction(room.stored("moved").copy(isDeleted = true))
        form { start(transactionId = fee.id) }.apply {
            assertThat(uiState.value.type).isEqualTo(TransactionType.EXPENSE)
            assertThat(uiState.value.recordId).isEqualTo(fee.id)
        }
        Unit
    }

    @Test
    fun `a copy of a transfer costs the same again`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()
        form { start(repeatId = "moved") }.apply {
            assertThat(uiState.value.fee).isEqualTo("2.50")
            saveIt()
        }
        room.assertBalances("bank" to "795.00", "cash" to "300.00")

        // Also from the form in which it is edited
        form { start(transactionId = "moved") }.apply {
            repeat()
            saveIt()
        }
        assertThat(all().count { it.isTransferFee }).isEqualTo(3)
        room.assertBalances("bank" to "692.50", "cash" to "400.00")
    }

    @Test
    fun `a transfer that becomes an expense, or comes out of a savings goal, costs nothing`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()
        room.wallets.insertWallet(
            Wallet(id = "goal", name = "Trip", balance = BigDecimal("500"), openingBalance = BigDecimal("500"), currency = "USD", kind = WalletKind.SAVINGS)
        )
        form { start(transactionId = "moved") }.apply {
            onWalletSelected(wallets.getValue("goal"))
            saveIt()
        }
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "1000.00", "cash" to "200.00", "goal" to "400.00")
        undoLast()
        form { start(transactionId = "moved") }.apply {
            onTypeSelected(TransactionType.EXPENSE)
            saveIt()
        }
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "900.00", "cash" to "100.00")
    }

    @Test
    fun `a fee that is no amount is reported next to its field`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.TRANSFER) }.apply {
            onAmountChanged("100")
            onFeeChanged("a lot")
            save()
            assertThat(uiState.value.feeError).isInstanceOf(UiText.Resource::class.java)
            assertThat((uiState.value.feeError as UiText.Resource).id).isEqualTo(R.string.error_amount_not_a_number)
            // For an expense nobody asks about it
            onTypeSelected(TransactionType.EXPENSE)
            saveIt()
        }
        room.assertBalances("bank" to "900.00")
    }
}
