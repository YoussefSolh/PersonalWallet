package com.youssefsolh.personalwallet.presentation.compare

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.usecase.CompareBalanceUseCase
import com.youssefsolh.personalwallet.domain.usecase.Comparison
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import com.youssefsolh.personalwallet.testutil.finish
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

/** A comparison from the first tick to the last, on a real database that tells the page about every change. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CompareViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val savedEntries = SavedEntries()
    private val opened = mutableListOf<CompareViewModel>()
    private var clock = 0L

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        clock = time.at("2026-03-15T14:00")
        room.setUp()
        save(expense("shop", "30.00", from = "bank", time = clock - 1))
        save(expense("rent", "600.00", from = "bank", time = clock - 2))
        save(expense("earlier", "10.00", from = "bank", time = clock - 3).copy(isChecked = true, updatedAt = 1L))
    }

    @After
    fun tearDown() {
        opened.forEach { it.finish() }
        Dispatchers.resetMain()
        room.close()
    }

    private suspend fun save(transaction: Transaction) = room.add(transaction).getOrThrow()

    private fun open(saved: SavedStateHandle = SavedStateHandle(), walletId: String = "bank") = CompareViewModel(
        CompareBalanceUseCase(room.wallets, room.transactions, room.list, room.sum, room.add, room.runner, room.debts),
        room.list, savedEntries, saved, Dispatchers.IO
    ).apply {
        opened += this
        now = { clock }
        start(walletId)
    }

    private fun CompareViewModel.waitFor(condition: (CompareUiState) -> Boolean): CompareUiState =
        runBlocking { withTimeout(10_000) { uiState.first(condition) } }

    private fun CompareUiState.ids() = rows.map { it.id }.toList()

    @Test
    fun `what is not ticked is listed, and stays when it is`() {
        val viewModel = open()
        val first = viewModel.waitFor { !it.isLoading }
        assertThat(first.ids()).containsExactly("shop", "rent").inOrder()
        assertThat(first.ticked!!.amount).isEqualTo(BigDecimal("990.00"))

        viewModel.tick("shop", isFound = true)

        val ticked = viewModel.waitFor { it.ticked!!.tickedCount == 2 && it.rows.first().item.transaction.isChecked }
        assertThat(ticked.ticked!!.amount).isEqualTo(BigDecimal("960.00"))
        assertThat(ticked.ids()).containsExactly("shop", "rent").inOrder()

        viewModel.tick("shop", isFound = false)
        viewModel.waitFor { it.ticked!!.tickedCount == 1 }
    }

    @Test
    fun `what was ticked before is only listed when asked for`() {
        val viewModel = open()
        viewModel.waitFor { !it.isLoading }

        viewModel.onEarlierShown(true)
        val all = viewModel.waitFor { it.rows.count() == 3 }
        assertThat(all.ids()).containsExactly("shop", "rent", "earlier").inOrder()
        assertThat(all.withEarlier).isTrue()

        viewModel.onEarlierShown(false)
        viewModel.waitFor { it.rows.count() == 2 }
    }

    @Test
    fun `the balance of the bank is compared with every tick`() {
        val viewModel = open()
        viewModel.waitFor { !it.isLoading }
        assertThat(viewModel.uiState.value.comparison).isNull()

        viewModel.onBankChanged("360")
        assertThat(viewModel.uiState.value.comparison).isEqualTo(Comparison.SameBalance)

        // The bank does not know about the shop yet
        viewModel.onBankChanged("390")
        val before = viewModel.waitFor { it.difference != null }
        assertThat(before.difference).isEqualTo(BigDecimal("-600.00"))
        assertThat(viewModel.waitFor { it.suspect != null }.suspect!!.id).isEqualTo("rent")

        viewModel.tick("rent", isFound = true)
        val after = viewModel.waitFor { it.comparison == Comparison.Match && it.ticked!!.openCount == 1 }
        assertThat(after.difference).isNull()
        viewModel.waitFor { it.suspect == null }
    }

    @Test
    fun `without a single tick there is no difference yet`() {
        val viewModel = open(walletId = "cash")
        runBlocking { save(expense("coffee", "3.00", time = clock)) }
        viewModel.waitFor { !it.isLoading && it.ticked!!.openCount == 1 }
        viewModel.onBankChanged("50")
        assertThat(viewModel.uiState.value.comparison).isEqualTo(Comparison.Difference(BigDecimal("-50.00")))
        assertThat(viewModel.uiState.value.difference).isNull()

        viewModel.tick("coffee", isFound = true)
        assertThat(viewModel.waitFor { it.difference != null }.difference).isEqualTo(BigDecimal("-47.00"))
    }

    @Test
    fun `all are ticked at once, and that can be taken back`() {
        val viewModel = open()
        viewModel.waitFor { !it.isLoading }

        viewModel.tickAll()
        val done = viewModel.waitFor { it.ticked!!.openCount == 0 && it.message != null }
        assertThat(done.message).isEqualTo(uiText(R.string.compare_all_ticked))

        viewModel.untick(done.tickedAtOnce!!)
        viewModel.onMessageShown()
        val undone = viewModel.waitFor { it.ticked!!.openCount == 2 }
        assertThat(undone.message).isNull()
        assertThat(undone.tickedAtOnce).isNull()
    }

    @Test
    fun `the difference is booked, announced and can be undone`() = runBlocking {
        val viewModel = open()
        viewModel.waitFor { !it.isLoading }
        viewModel.tickAll()
        viewModel.onBankChanged("355.50")
        viewModel.waitFor { it.difference?.compareTo(BigDecimal("-4.50")) == 0 }

        viewModel.adjust()
        // A second tap that comes too soon
        viewModel.adjust()

        viewModel.waitFor { it.comparison == Comparison.Match }
        room.assertBalances("bank" to "355.50")
        val notice = withTimeout(10_000) { savedEntries.notice.first { it != null }!! }
        assertThat(notice.text).isEqualTo(
            uiText(R.string.compare_adjusted, UiText.Money(BigDecimal("-4.50"), viewModel.uiState.value.wallet!!.unit))
        )

        room.undoSaved(notice.entry!!).getOrThrow()
        viewModel.waitFor { it.difference?.compareTo(BigDecimal("-4.50")) == 0 }
        room.assertBalances("bank" to "360.00")
    }

    @Test
    fun `what was typed and what was ticked are there again after Android has closed the app`() {
        val saved = SavedStateHandle()
        val before = open(saved)
        before.waitFor { !it.isLoading }
        before.onBankChanged("990")
        before.tick("shop", isFound = true)
        before.waitFor { it.rows.first().item.transaction.isChecked }

        // Hours later
        clock = System.currentTimeMillis() + 10_000_000
        val after = open(saved.afterProcessDeath()).waitFor { !it.isLoading }
        assertThat(after.bank).isEqualTo("990")
        // It goes on from when it was opened first: what was ticked then is still in sight
        assertThat(after.ids()).containsExactly("shop", "rent").inOrder()
    }

    @Test
    fun `a wallet that is gone is explained`() {
        val viewModel = open(walletId = "nowhere")
        assertThat(viewModel.waitFor { it.loadError != null }.loadError).isEqualTo(uiText(R.string.error_wallet_not_found))
    }
}
