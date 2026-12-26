package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.income
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** What the ticks come to, what a difference can be about, and when an entry loses its tick. */
@RunWith(RobolectricTestRunner::class)
class CompareBalanceUseCaseTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val room = RoomWallet()
    private val compare = CompareBalanceUseCase(room.wallets, room.transactions, room.list, room.sum, room.add, room.runner, room.debts)
    private val now by lazy { time.at("2026-03-15T14:00") }

    /** Cash starts with 100.00 and the bank with 1000.00. */
    @Before
    fun setUp() = runBlocking {
        room.setUp()
        save(expense("shop", "30.00", from = "bank", time = time.at("2026-03-14T18:00")))
        save(income("pay", "500.00", to = "bank", time = time.at("2026-03-12T09:00")))
        save(transfer("withdrawn", "20.00", from = "bank", to = "cash", time = time.at("2026-03-10T09:00")))
    }

    @After
    fun close() = room.close()

    private suspend fun save(transaction: Transaction) = room.add(transaction).getOrThrow()

    private suspend fun tick(id: String, isFound: Boolean = true) = compare.tick(id, isFound).getOrThrow()

    private suspend fun ticked(walletId: String = "bank") = compare.observe(walletId, now).first()!!

    private suspend fun isTicked(id: String) = room.stored(id).isChecked

    private suspend fun suspect(difference: String, walletId: String = "bank") =
        compare.findSuspect(walletId, BigDecimal(difference), now)?.id

    @Test
    fun `what is ticked is added to the starting balance`() = runBlocking {
        assertThat(ticked()).isEqualTo(
            TickedBalance(room.wallets.getWalletById("bank")!!, BigDecimal("1000.00"), BigDecimal("1450.00"), tickedCount = 0, openCount = 3)
        )
        tick("shop")
        val afterOne = ticked()
        assertThat(afterOne.amount).isEqualTo(BigDecimal("970.00"))
        assertThat(afterOne.withAll).isEqualTo(BigDecimal("1450.00"))
        assertThat(afterOne.tickedCount to afterOne.openCount).isEqualTo(1 to 2)

        tick("shop", isFound = false)
        assertThat(ticked().amount).isEqualTo(BigDecimal("1000.00"))
        room.assertBalances("bank" to "1450.00", "cash" to "120.00")
    }

    /** A difference that is wrong for a moment could be booked in that moment. */
    @Test
    fun `a tick counts in everything at the same moment`() = runBlocking {
        val seen = mutableListOf<TickedBalance>()
        val watching = async {
            withTimeout(10_000) { compare.observe("bank", now).onEach { seen += it!! }.first { it!!.tickedCount == 3 } }
        }
        for (id in listOf("shop", "pay", "withdrawn")) {
            val before = seen.size
            tick(id)
            // Until it has been seen, so that each of them is a change of its own
            withTimeout(10_000) { while (seen.size == before) delay(5) }
        }
        watching.await()

        for (state in seen) {
            assertWithMessage("$state").that(state.tickedCount + state.openCount).isEqualTo(3)
            assertWithMessage("$state").that(state.withAll).isEqualTo(BigDecimal("1450.00"))
        }
    }

    @Test
    fun `the comparison says what is left`() = runBlocking {
        tick("shop")
        val ticked = ticked()
        assertThat(ticked.compareWith(BigDecimal("970"))).isEqualTo(Comparison.Match)
        // Nothing is wrong, the user only has not ticked it all
        assertThat(ticked.compareWith(BigDecimal("1450"))).isEqualTo(Comparison.SameBalance)
        assertThat(ticked.compareWith(BigDecimal("1000.50"))).isEqualTo(Comparison.Difference(BigDecimal("30.50")))
        assertThat(ticked.compareWith(BigDecimal("-10"))).isEqualTo(Comparison.Difference(BigDecimal("-980.00")))
        room.addWallet("empty", "5.00")
        assertThat(ticked("empty").compareWith(BigDecimal("5"))).isEqualTo(Comparison.Match)
    }

    @Test
    fun `a transfer has one tick for both of its wallets`() = runBlocking {
        tick("withdrawn")
        assertThat(ticked("bank").amount).isEqualTo(BigDecimal("980.00"))
        assertThat(ticked("cash").amount).isEqualTo(BigDecimal("120.00"))
        assertThat(ticked("cash").openCount).isEqualTo(0)
    }

    @Test
    fun `money from another currency counts as what arrived`() = runBlocking {
        room.addWallet("trip", "0.00", currency = "EUR")
        save(transfer("changed", "100.00", from = "bank", to = "trip", time = now))
        tick("changed")
        assertThat(ticked("trip").amount).isEqualTo(BigDecimal("90.00"))
        assertThat(ticked("bank").amount).isEqualTo(BigDecimal("900.00"))
    }

    @Test
    fun `a tick goes when something else has arrived than was found`() = runBlocking {
        room.addWallet("trip", "0.00", currency = "EUR")
        save(transfer("changed", "100.00", from = "bank", to = "trip", time = now))
        tick("changed")
        val stored = room.stored("changed")

        room.update(stored, stored, received = BigDecimal("90.00")).getOrThrow()
        assertThat(isTicked("changed")).isTrue()
        room.update(stored, stored, received = BigDecimal("88.80")).getOrThrow()
        assertThat(isTicked("changed")).isFalse()
        room.assertBalances("trip" to "88.80", "bank" to "1350.00")
    }

    @Test
    fun `what is dated after today is not looked for`() = runBlocking {
        save(expense("tonight", "1.00", from = "bank", time = time.at("2026-03-15T23:59")))
        save(expense("tomorrow", "2.00", from = "bank", time = time.at("2026-03-16T00:00")))
        assertThat(ticked().openCount).isEqualTo(4)
        assertThat(ticked().withAll).isEqualTo(BigDecimal("1449.00"))

        assertThat(compare.tickAll("bank", now).getOrThrow()).containsExactly("shop", "pay", "withdrawn", "tonight")
        assertThat(isTicked("tomorrow")).isFalse()
        // The bank may have dated it another way
        tick("tomorrow")
        assertThat(ticked().amount).isEqualTo(BigDecimal("1447.00"))
    }

    @Test
    fun `all are ticked at once, and taking that back leaves what was ticked before`() = runBlocking {
        tick("shop")
        val all = compare.tickAll("bank", now).getOrThrow()
        assertThat(all).containsExactly("pay", "withdrawn")
        assertThat(ticked().compareWith(BigDecimal("1450.00"))).isEqualTo(Comparison.Match)

        compare.untick(all).getOrThrow()
        assertThat(ticked().tickedCount).isEqualTo(1)
        assertThat(isTicked("shop")).isTrue()
    }

    @Test
    fun `thousands of entries are ticked at once`() = runBlocking {
        room.runner.runInTransaction {
            repeat(2_500) { room.transactions.insertTransaction(expense("e$it", "0.01", from = "bank", time = now - it)) }
        }
        assertThat(compare.tickAll("bank", now).getOrThrow()).hasSize(2_503)
        assertThat(ticked().openCount).isEqualTo(0)
    }

    @Test
    fun `an entry that is just as much as the difference is found`() = runBlocking {
        assertThat(suspect("-30")).isEqualTo("shop")
        assertThat(suspect("500.00")).isEqualTo("pay")
        assertThat(suspect("30")).isNull()
        assertThat(suspect("-20")).isEqualTo("withdrawn")
        assertThat(suspect("20", walletId = "cash")).isEqualTo("withdrawn")

        // Ticked by mistake: without it the difference would be gone
        tick("shop")
        assertThat(suspect("30")).isEqualTo("shop")
        assertThat(suspect("-30")).isNull()

        // Nobody looks for one from last year
        save(expense("old", "77.00", from = "bank", time = time.at("2025-12-01T12:00")))
        assertThat(suspect("-77")).isNull()
        save(expense("new", "77.00", from = "bank", time = time.at("2026-01-02T12:00")))
        assertThat(suspect("-77")).isEqualTo("new")
    }

    @Test
    fun `a difference is booked as an adjustment that is ticked`() = runBlocking {
        for ((counted, category) in listOf(
            "87.50" to SystemCategories.ADJUSTMENT_EXPENSE, "91.25" to SystemCategories.ADJUSTMENT_INCOME, "-3.00" to SystemCategories.ADJUSTMENT_EXPENSE
        )) {
            compare.tickAll("cash", now).getOrThrow()
            val seen = ticked("cash")
            val difference = seen.compareWith(BigDecimal(counted)) as Comparison.Difference

            val booked = compare.adjust("cash", difference.amount, seen.amount, now).getOrThrow()!!
            // A second tap, before the screen shows the new balance
            assertThat(compare.adjust("cash", difference.amount, seen.amount, now).getOrThrow()).isNull()

            assertThat(room.stored(booked.id).categoryId).isEqualTo(category)
            assertThat(isTicked(booked.id)).isTrue()
            assertThat(ticked("cash").compareWith(BigDecimal(counted))).isEqualTo(Comparison.Match)
            room.assertBalances("cash" to counted, "bank" to "1450.00")
        }
    }

    @Test
    fun `an entry loses its tick with the amount, the wallet, the type or the day`() = runBlocking {
        val changes = mapOf<String, (Transaction) -> Transaction>(
            "amount" to { it.copy(amount = BigDecimal("30.01")) },
            "wallet" to { it.copy(fromWalletId = "cash") },
            "type" to { it.copy(type = TransactionType.INCOME, fromWalletId = null, toWalletId = "bank", categoryId = "income_salary") },
            "day" to { it.copy(timestamp = time.at("2026-03-13T18:00")) }
        )
        for ((what, change) in changes) {
            val id = "changed $what"
            save(expense(id, "30.00", from = "bank", time = time.at("2026-03-14T18:00")))
            tick(id)
            val before = room.stored(id)
            room.update(before, change(before)).getOrThrow()
            assertWithMessage(what).that(isTicked(id)).isFalse()

            // Undone, it is again what was found
            room.undoSaved(SavedEntry(room.stored(id), before)).getOrThrow()
            assertWithMessage("$what, undone").that(isTicked(id)).isTrue()
        }
    }

    @Test
    fun `other words and another time of the same day keep the tick`() = runBlocking {
        tick("shop")
        val before = room.stored("shop")
        room.update(
            before,
            before.copy(
                amount = BigDecimal("30"), description = "Market", categoryId = "expense_groceries", timestamp = time.at("2026-03-14T00:00")
            )
        ).getOrThrow()
        assertThat(isTicked("shop")).isTrue()
        assertThat(room.stored("shop").description).isEqualTo("Market")
    }

    @Test
    fun `a wallet that is gone can't be compared`() = runBlocking {
        assertThat(compare.observe("nowhere", now).first()).isNull()
    }
}
