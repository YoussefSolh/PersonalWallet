package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.model.canBeRepeated
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.util.withFreshIds
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What becomes of the fee when something is done to its transfer. On a real database, so the balances are the app's own. */
@RunWith(RobolectricTestRunner::class)
class TransferFeeTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val settle = SettleDebtUseCase(room.transactions, room.wallets, room.add, room.runner)
    private val moved by lazy { transfer("moved", "100.00", from = "bank", to = "cash", time = time.at("2026-03-10T09:00")) }

    /** Cash starts with 100.00 and the bank with 1000.00. */
    @Before
    fun setUp() = runBlocking { room.setUp() }

    @After
    fun close() = room.close()

    private suspend fun move(fee: String? = "2.50", transfer: Transaction = moved) =
        room.add(transfer, fee?.let { BigDecimal(it) }).getOrThrow()

    private suspend fun change(fee: String? = null, change: (Transaction) -> Transaction = { it }): SavedEntry {
        val before = room.stored("moved")
        val feeBefore = fee()
        room.update(before, change(before), fee?.let { BigDecimal(it) }).getOrThrow()
        return SavedEntry(room.stored("moved"), before, feeBefore)
    }

    private suspend fun fee(transferId: String = "moved") = room.transactions.findFeeOf(transferId)

    private suspend fun all() = room.transactions.getAllTransactions().first()

    @Test
    fun `a fee is an expense of its own in the wallet that pays`() = runBlocking {
        move()

        room.assertBalances("bank" to "897.50", "cash" to "200.00")
        val fee = fee()!!
        assertThat(fee.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(fee.fromWalletId to fee.toWalletId).isEqualTo("bank" to null)
        assertThat(fee.categoryId).isEqualTo("expense_other")
        assertThat(fee.timestamp).isEqualTo(moved.timestamp)
        assertThat(fee.isTransferFee).isTrue()
        assertThat(fee.canBeRepeated).isFalse()

        // Reports count it, and lists have it right below its transfer
        assertThat(room.sum(TransactionFilter(onlyInReports = true)).first().moneyOut).isEqualTo(BigDecimal("2.50"))
        assertThat(room.list(TransactionFilter()).first().rows.map { it.id }).containsExactly("moved", fee.id).inOrder()
    }

    @Test
    fun `most transfers cost nothing`() = runBlocking {
        move(fee = null)
        move(fee = "0", transfer = moved.copy(id = "free"))
        assertThat(all().map { it.id }).containsExactly("moved", "free")
        room.assertBalances("bank" to "800.00", "cash" to "300.00")
    }

    @Test
    fun `the fee goes along to another day and another wallet`() = runBlocking {
        move()
        room.addWallet("trip", "500.00", currency = "EUR")
        val day = time.at("2026-02-01T12:00")

        // Whoever changes the transfer without knowing about its fee
        change { it.copy(fromWalletId = "trip", timestamp = day, description = "For the flat") }

        val fee = fee()!!
        assertThat(fee.fromWalletId).isEqualTo("trip")
        assertThat(fee.timestamp).isEqualTo(day)
        assertThat(fee.originalCurrency).isEqualTo("EUR")
        assertThat(fee.description).isEmpty()
        room.assertBalances("bank" to "1000.00", "trip" to "397.50", "cash" to "211.11")
    }

    @Test
    fun `a fee can be changed, taken away and added later`() = runBlocking {
        move()
        val first = fee()!!
        change(fee = "4.00")
        assertThat(fee()!!.id).isEqualTo(first.id)
        room.assertBalances("bank" to "896.00", "cash" to "200.00")

        change(fee = "0")
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "900.00", "cash" to "200.00")

        change(fee = "1.25")
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("1.25"))
        room.assertBalances("bank" to "898.75", "cash" to "200.00")
    }

    @Test
    fun `a transfer that becomes an expense has no fee any more`() = runBlocking {
        move()
        change { it.copy(type = TransactionType.EXPENSE, toWalletId = null, categoryId = "expense_rent") }
        assertThat(all().single().isTransferFee).isFalse()
        room.assertBalances("bank" to "900.00", "cash" to "100.00")
    }

    @Test
    fun `both are deleted together and come back together`() = runBlocking {
        move()
        val deletion = room.delete(room.stored("moved")).getOrThrow()!!
        assertThat(all()).isEmpty()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")

        // Twice, as with a second tap
        repeat(2) { room.undoDelete(deletion).getOrThrow() }
        assertThat(all()).hasSize(2)
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
    }

    @Test
    fun `a fee that is deleted by itself leaves its transfer`() = runBlocking {
        move()
        val deletion = room.delete(fee()!!).getOrThrow()!!
        assertThat(all().map { it.id }).containsExactly("moved")
        room.assertBalances("bank" to "900.00", "cash" to "200.00")

        room.undoDelete(deletion).getOrThrow()
        assertThat(fee()).isNotNull()
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
    }

    @Test
    fun `it comes back to its transfer, unless that has another wallet or another fee by now`() = runBlocking {
        move()
        suspend fun deleteFee() = room.delete(fee()!!).getOrThrow()!!
        room.undoDelete(deleteFee()).getOrThrow()
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))

        val withAnother = deleteFee()
        change(fee = "1.00")
        room.undoDelete(withAnother).getOrThrow()
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("1.00"))
        // Both were paid, so both count
        assertThat(room.stored(withAnother.transaction.id).relatedTransactionId).isNull()
        room.assertBalances("bank" to "896.50", "cash" to "200.00")

        val fromTheBank = deleteFee()
        room.addWallet("spare", "500.00")
        change { it.copy(fromWalletId = "spare") }
        room.undoDelete(fromTheBank).getOrThrow()
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "996.50", "spare" to "400.00", "cash" to "200.00")
    }

    @Test
    fun `undoing what was just saved undoes the fee too`() = runBlocking {
        move()
        room.undoSaved(SavedEntry(room.stored("moved"))).getOrThrow()
        assertThat(all()).isEmpty()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")

        move(transfer = moved.copy(id = "again"))
        room.delete(room.stored("again")).getOrThrow()
        move(transfer = moved.copy(id = "moved2"))
        val before = room.stored("moved2")
        val feeBefore = fee("moved2")!!
        for (fee in listOf("4.00", "0", null)) {
            room.update(before, before.copy(amount = BigDecimal("50.00"), fromWalletId = "cash", toWalletId = "bank"), fee?.let { BigDecimal(it) })
                .getOrThrow()
            room.undoSaved(SavedEntry(room.stored("moved2"), before, feeBefore)).getOrThrow()
            assertThat(fee("moved2")!!.copy(updatedAt = 0)).isEqualTo(feeBefore.copy(updatedAt = 0))
            room.assertBalances("bank" to "897.50", "cash" to "200.00")
        }
    }

    @Test
    fun `undoing a change that added a fee takes it away again`() = runBlocking {
        move(fee = null)
        val saved = change(fee = "3.00")
        room.assertBalances("bank" to "897.00", "cash" to "200.00")
        room.undoSaved(saved).getOrThrow()
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "900.00", "cash" to "200.00")
    }

    @Test
    fun `a debt between wallets and what settles it are nobody's fee`() = runBlocking {
        move(transfer = moved.copy(isDebt = true, description = "Until payday"))
        settle(room.stored("moved")).getOrThrow()
        val settlement = all().single { it.id != "moved" && !it.isTransferFee }

        assertThat(room.stored("moved").relatedTransactionId).isEqualTo(settlement.id)
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))
        assertThat(fee(settlement.id)).isNull()
        assertThat(room.transactions.findDebtSettledBy(settlement.id)!!.id).isEqualTo("moved")
        room.assertBalances("bank" to "997.50", "cash" to "100.00")

        // The debt is open again, and what it cost to lend the money stays spent
        room.delete(settlement).getOrThrow()
        assertThat(room.stored("moved").debtSettled).isFalse()
        assertThat(fee()).isNotNull()
        room.delete(room.stored("moved")).getOrThrow()
        assertThat(all()).isEmpty()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")
    }

    @Test
    fun `a settlement that becomes an expense is not taken for a fee`() = runBlocking {
        val debt = moved.copy(isDebt = true, description = "Until payday")
        move(fee = null, transfer = debt)
        settle(room.stored("moved")).getOrThrow()
        val settlement = all().single { it.id != "moved" }
        // As it was in earlier versions: the debt is gone, what settled it is still there
        room.transactions.updateTransaction(room.stored("moved").copy(isDeleted = true))

        room.update(settlement, settlement.copy(type = TransactionType.EXPENSE, toWalletId = null, categoryId = "expense_rent")).getOrThrow()

        assertThat(all().single().isTransferFee).isFalse()
    }

    @Test
    fun `a savings goal pays no fee, and then nothing is moved either`() = runBlocking {
        room.wallets.insertWallet(
            Wallet(
                id = "goal", name = "Trip", balance = BigDecimal("50.00"), openingBalance = BigDecimal("50.00"),
                currency = "USD", kind = WalletKind.SAVINGS
            )
        )
        val result = room.add(transfer("out", "10.00", from = "goal", to = "cash"), BigDecimal.ONE)
        assertThat((result.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.GOAL_TAKES_ONLY_TRANSFERS)
        assertThat(all()).isEmpty()
        room.assertBalances("goal" to "50.00", "cash" to "100.00")

        // Into it is another matter: there the bank pays
        move(transfer = moved.copy(toWalletId = "goal"))
        room.assertBalances("goal" to "150.00", "bank" to "897.50")
    }

    @Test
    fun `a wallet that is deleted takes its fees along, and leaves the transfer to the other one`() = runBlocking {
        move()
        DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)("bank").getOrThrow()
        assertThat(all().map { it.id }).containsExactly("moved")
        room.assertBalances("cash" to "200.00")
        // It can still be changed
        change { it.copy(description = "From the old account") }
        room.assertBalances("cash" to "200.00")
    }

    @Test
    fun `the fee of an imported transfer belongs to the import`() = runBlocking {
        move(fee = null, transfer = moved.copy(importId = "file"))
        change(fee = "2.50")
        assertThat(fee()!!.importId).isEqualTo("file")
    }

    @Test
    fun `a fee has a tick of its own`() = runBlocking {
        move(transfer = moved.copy(isChecked = true))
        assertThat(fee()!!.isChecked).isTrue()
        change(fee = "2.60")
        assertThat(fee()!!.isChecked).isFalse()
        assertThat(room.stored("moved").isChecked).isTrue()
    }

    @Test
    fun `it is still the fee of its transfer after a backup came back under new ids`() = runBlocking {
        move()
        val restored = BackupData(wallets = emptyList(), transactions = all(), categories = emptyList()).withFreshIds().transactions
        val transfer = restored.single { it.type == TransactionType.TRANSFER }
        assertThat(transfer.id).isNotEqualTo("moved")
        assertThat(restored.single { it.isTransferFee }.relatedTransactionId).isEqualTo(transfer.id)
    }

    @Test
    fun `each finds the other`() = runBlocking {
        val find = FindFeeOrTransferUseCase(room.transactions, room.list)
        move()
        room.add(expense("coffee", "3.00", time = moved.timestamp)).getOrThrow()
        val fee = fee()!!
        assertThat(find(room.stored("moved"))!!.id).isEqualTo(fee.id)
        val transfer = find(fee)!!
        assertThat(transfer.id).isEqualTo("moved")
        assertThat(transfer.fromWalletName to transfer.toWalletName).isEqualTo("bank" to "cash")
        assertThat(find(room.stored("coffee"))).isNull()

        room.delete(fee).getOrThrow()
        assertThat(find(room.stored("moved"))).isNull()
    }
}
