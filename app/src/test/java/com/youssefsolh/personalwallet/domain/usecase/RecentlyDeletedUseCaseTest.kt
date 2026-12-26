package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.income
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import io.mockk.coVerify
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What can be put back, what comes back with it, and what is gone for good. On a real database, so the balances are the app's own. */
@RunWith(RobolectricTestRunner::class)
class RecentlyDeletedUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val attachments: AttachmentRepository = mockk(relaxed = true)
    private val settle = SettleDebtUseCase(room.transactions, room.wallets, room.add, room.runner)
    private val recently =
        RecentlyDeletedUseCase(room.transactions, room.wallets, attachments, room.list, room.shared, room.runner)

    private val day = 24L * 60 * 60 * 1000
    private val now = System.currentTimeMillis()

    /** Cash starts with 100.00 and the bank with 1000.00. */
    @Before
    fun setUp() = runBlocking { room.setUp() }

    @After
    fun close() = room.close()

    private suspend fun add(transaction: Transaction, fee: String? = null) =
        room.add(transaction, fee?.let { BigDecimal(it) }).getOrThrow()

    private suspend fun delete(vararg ids: String) = ids.forEach { room.delete(room.stored(it)).getOrThrow() }

    /** As if it had been deleted so many days ago. */
    private suspend fun deletedBefore(id: String, days: Double) =
        room.transactions.updateTransaction(findDeleted(id)!!.copy(updatedAt = now - (days * day).toLong()))

    private suspend fun findDeleted(id: String) =
        room.transactions.search(TransactionFilter(deletedSince = 0L)).first().firstOrNull { it.id == id }

    private suspend fun page() = recently.observe(now).first()

    private fun RecentlyDeleted.ids() = entries.map { it.id }

    private suspend fun putBack(vararg ids: String) = recently.putBack(ids.toSet()).getOrThrow()

    private suspend fun existing() = room.transactions.getAllTransactions().first().map { it.id }

    @Test
    fun `what was deleted last comes first, with the days that are left`() = runBlocking {
        listOf("today", "lastWeek", "longAgo", "tooLongAgo", "stays").forEach { add(expense(it, "1.00")) }
        delete("today", "lastWeek", "longAgo", "tooLongAgo")
        deletedBefore("today", 0.0)
        deletedBefore("lastWeek", 7.5)
        deletedBefore("longAgo", 29.9)
        deletedBefore("tooLongAgo", 30.1)

        assertThat(page().entries.map { it.id to it.daysLeft })
            .containsExactly("today" to 30, "lastWeek" to 23, "longAgo" to 1).inOrder()
        assertThat(page().lostIds).isEmpty()
        assertThat(page().entries.first().row.fromWalletName).isEqualTo("cash")
    }

    @Test
    fun `one or several come back, and the balances are right`() = runBlocking {
        add(expense("shop", "30.00", from = "bank"))
        add(income("pay", "500.00", to = "bank"))
        add(transfer("moved", "20.00", from = "bank", to = "cash"))
        delete("shop", "pay", "moved")
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")

        assertThat(putBack("shop")).isEqualTo(0)
        room.assertBalances("bank" to "970.00", "cash" to "100.00")
        assertThat(page().ids()).containsExactly("pay", "moved")

        assertThat(putBack("pay", "moved", "shop", "nothing")).isEqualTo(0)
        room.assertBalances("bank" to "1450.00", "cash" to "120.00")
        assertThat(page().entries).isEmpty()
        assertThat(existing()).containsExactly("shop", "pay", "moved")
        Unit
    }

    @Test
    fun `without a wallet there is nowhere to put it, a transfer needs one of two`() = runBlocking {
        add(expense("before", "1.00", from = "bank"))
        add(expense("with", "2.00", from = "bank"))
        add(transfer("moved", "20.00", from = "bank", to = "cash"))
        delete("before", "moved")
        DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)("bank").getOrThrow()

        assertThat(page().ids()).containsExactly("moved")
        assertThat(page().lostIds).containsExactly("before", "with")
        assertThat(putBack("before", "moved")).isEqualTo(1)
        room.assertBalances("cash" to "120.00")

        DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)("cash").getOrThrow()
        delete("moved")
        assertThat(page().entries).isEmpty()
        assertThat(page().lostIds).containsExactly("before", "with", "moved")
        Unit
    }

    @Test
    fun `a transfer comes back without its fee when the wallet that paid it is gone`() = runBlocking {
        add(transfer("moved", "20.00", from = "bank", to = "cash"), fee = "1.50")
        delete("moved")
        DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)("bank").getOrThrow()
        assertThat(page().entries.single().fee).isNull()
        assertThat(page().lostIds).hasSize(1)

        assertThat(putBack("moved")).isEqualTo(0)
        // It would be spending in the reports, and in no wallet
        assertThat(existing()).containsExactly("moved")
        assertThat(page().lostIds).hasSize(1)
        room.assertBalances("cash" to "120.00")
    }

    @Test
    fun `an amount does not come back in another currency`() = runBlocking {
        room.addWallet("trip", "0.00", currency = "EUR")
        room.addWallet("spare", "0.00")
        add(expense("museum", "12.00", from = "trip"))
        add(transfer("changed", "100.00", from = "bank", to = "trip"))
        add(transfer("moved", "10.00", from = "bank", to = "spare"))
        delete("museum", "changed", "moved")
        assertThat(page().ids()).containsExactly("museum", "changed", "moved")

        // Without a single transaction the wallet can get another currency
        val edit = EditWalletUseCase(room.wallets, room.transactions, room.add, room.runner)
        edit("trip", name = "Trip", balance = null, currency = "USD").getOrThrow()

        assertThat(page().ids()).containsExactly("changed", "moved")
        assertThat(page().lostIds).containsExactly("museum")
        assertThat(putBack("museum", "changed", "moved")).isEqualTo(1)
        // The transfer did leave the bank. Where it went is another wallet now
        room.assertBalances("trip" to "0.00", "bank" to "890.00", "spare" to "10.00")
        assertThat(room.stored("changed").toWalletId).isNotEqualTo("trip")

        // In the old currency it is the same amount again
        edit("trip", name = "Trip", balance = null, currency = "EUR").getOrThrow()
        assertThat(page().ids()).containsExactly("museum")
        assertThat(putBack("museum")).isEqualTo(0)
        room.assertBalances("trip" to "-12.00", "bank" to "890.00", "spare" to "10.00")
    }

    @Test
    fun `what belongs to a debt with a person is not put back by itself`() = runBlocking {
        add(expense("lent", "10.00").copy(categoryId = SystemCategories.DEBT_LENT))
        room.delete(room.stored("lent"), fromDebt = true).getOrThrow()
        assertThat(page().entries).isEmpty()
        assertThat(page().lostIds).containsExactly("lent")
        assertThat(putBack("lent")).isEqualTo(1)
        room.assertBalances("cash" to "100.00")
    }

    @Test
    fun `a transfer and its fee are one line and stay together`() = runBlocking {
        add(transfer("moved", "100.00"), fee = "2.50")
        delete("moved")

        val entry = page().entries.single()
        assertThat(entry.id).isEqualTo("moved")
        assertThat(entry.fee!!.item.transaction.amount).isEqualTo(BigDecimal("2.50"))

        putBack("moved")
        assertThat(room.transactions.findFeeOf("moved")).isNotNull()
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
        assertThat(page().entries).isEmpty()
    }

    @Test
    fun `a fee that was deleted by itself goes back to its transfer`() = runBlocking {
        add(transfer("moved", "100.00"), fee = "2.50")
        val fee = room.transactions.findFeeOf("moved")!!
        delete(fee.id)
        // Meanwhile the transfer was found to be of another day
        room.stored("moved").let { room.update(it, it.copy(timestamp = 5_000L)).getOrThrow() }
        assertThat(page().ids()).containsExactly(fee.id)

        putBack(fee.id)
        assertThat(room.transactions.findFeeOf("moved")!!.timestamp).isEqualTo(5_000L)
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
    }

    @Test
    fun `where its transfer has another fee by now, or is gone, it is an expense like any other`() = runBlocking {
        add(transfer("moved", "100.00"), fee = "2.50")
        val first = room.transactions.findFeeOf("moved")!!
        room.stored("moved").let {
            room.update(it, it, fee = BigDecimal.ZERO).getOrThrow()
            room.update(it, it, fee = BigDecimal("3.00")).getOrThrow()
        }
        putBack(first.id)
        assertThat(room.stored(first.id).isTransferFee).isFalse()
        assertThat(room.transactions.findFeeOf("moved")!!.amount).isEqualTo(BigDecimal("3.00"))
        room.assertBalances("bank" to "894.50", "cash" to "200.00")

        // The transfer goes with the fee it had last, whichever went before that
        delete("moved")
        assertThat(page().entries.single().fee!!.item.transaction.amount).isEqualTo(BigDecimal("3.00"))
    }

    @Test
    fun `both at once find each other again, even if they were deleted one after the other`() = runBlocking {
        add(transfer("moved", "100.00"), fee = "2.50")
        val fee = room.transactions.findFeeOf("moved")!!
        delete(fee.id)
        deletedBefore(fee.id, 1.0)
        delete("moved")
        assertThat(page().ids()).containsExactly("moved", fee.id).inOrder()
        assertThat(page().entries.first().fee).isNull()

        putBack(fee.id, "moved")
        assertThat(room.transactions.findFeeOf("moved")!!.id).isEqualTo(fee.id)
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
    }

    @Test
    fun `what settled a debt settles it again, as long as that is open`() = runBlocking {
        add(transfer("debt", "40.00", from = "bank", to = "cash").copy(isDebt = true, description = "Until payday"))
        settle(room.stored("debt")).getOrThrow()
        val settlement = room.stored("debt").relatedTransactionId!!
        delete(settlement)
        assertThat(room.stored("debt").debtSettled).isFalse()

        assertThat(putBack(settlement)).isEqualTo(0)
        assertThat(room.stored("debt").relatedTransactionId).isEqualTo(settlement)
        assertThat(room.stored("debt").debtSettled).isTrue()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")

        // Settled another time in between: the money must not come back twice
        delete(settlement)
        settle(room.stored("debt")).getOrThrow()
        add(expense("shop", "5.00"))
        delete("shop")
        assertThat(putBack(settlement, "shop")).isEqualTo(1)
        assertThat(page().ids()).containsExactly(settlement)
        room.assertBalances("bank" to "1000.00", "cash" to "95.00")
    }

    @Test
    fun `a debt and what settled it can come back in one go`() = runBlocking {
        add(transfer("debt", "40.00", from = "bank", to = "cash").copy(isDebt = true, description = "Until payday"))
        settle(room.stored("debt")).getOrThrow()
        val settlement = room.stored("debt").relatedTransactionId!!
        delete(settlement, "debt")

        assertThat(putBack(settlement, "debt")).isEqualTo(0)
        assertThat(room.stored("debt").debtSettled).isTrue()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")
    }

    @Test
    fun `a tick at the bank comes back as well`() = runBlocking {
        add(expense("shop", "5.00").copy(isChecked = true))
        delete("shop")
        putBack("shop")
        assertThat(room.stored("shop").isChecked).isTrue()
    }

    @Test
    fun `deleted for good is gone, with its fee and its photos`() = runBlocking {
        add(transfer("moved", "100.00"), fee = "2.50")
        add(expense("shop", "5.00"))
        add(expense("stays", "1.00"))
        val fee = room.transactions.findFeeOf("moved")!!.id
        delete("moved", "shop")

        // What is not deleted can't be deleted for good
        recently.deleteForGood(setOf("moved", "stays")).getOrThrow()

        assertThat(page().ids()).containsExactly("shop")
        assertThat(findDeleted("moved")).isNull()
        assertThat(findDeleted(fee)).isNull()
        assertThat(putBack("moved")).isEqualTo(0)
        assertThat(existing()).containsExactly("stays")
        coVerify(exactly = 1) { attachments.discardUnsaved(match<Collection<String>> { it.toSet() == setOf("moved", fee) }) }
        room.assertBalances("bank" to "1000.00", "cash" to "99.00")
    }
}
