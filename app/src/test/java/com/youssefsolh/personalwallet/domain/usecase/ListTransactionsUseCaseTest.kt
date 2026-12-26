package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionList
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

/** Lists in days: which day a transaction is in, and what each day adds up to. */
class ListTransactionsUseCaseTest {

    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk()
    private val list = ListTransactionsUseCase(
        store.transactionRepository, categories, store.walletRepository, store.currencyRepository, photosOf("receipt"), store.personDebtRepository
    )

    private val utc = TimeZone.getTimeZone("UTC")
    private val food = Category(id = "food", name = "Food", icon = "", color = "#000000", type = TransactionType.EXPENSE)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addCurrency("XXX", "0")
        store.addWallet("cash", "0", "USD")
        store.addWallet("bank", "0", "USD")
        store.addWallet("trip", "0", "EUR")
        store.addWallet("odd", "0", "XXX")
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food))
    }

    private fun at(day: Int, hour: Int, minute: Int = 0, zone: TimeZone = utc, month: Int = Calendar.MARCH): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(2026, month, day, hour, minute, 0)
        }.timeInMillis

    private fun put(
        id: String,
        type: TransactionType,
        amount: String,
        from: String? = null,
        to: String? = null,
        time: Long = at(15, 12),
        arrived: String? = null
    ) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = "",
            categoryId = if (type == TransactionType.TRANSFER) SystemCategories.TRANSFER else food.id,
            fromWalletId = from, toWalletId = to, timestamp = time, destinationAmount = arrived?.let { BigDecimal(it) }
        )
    }

    private fun spend(id: String, amount: String, time: Long, from: String = "cash") =
        put(id, TransactionType.EXPENSE, amount, from = from, time = time)

    private suspend fun read(
        filter: TransactionFilter = TransactionFilter(),
        limit: Int? = null,
        zone: TimeZone = utc
    ): TransactionList = list(filter, limit, zone).first()

    private fun TransactionList.ids() = days.map { day -> day.rows.map { it.id } }

    @Test
    fun `each day comes once, the latest first, with what it adds up to`() = runTest {
        spend("coffee", "3.50", at(15, 9))
        put("pay", TransactionType.INCOME, "100", to = "bank", time = at(15, 8))
        spend("lunch", "12.25", at(14, 13))
        spend("bread", "2.75", at(14, 8))

        val result = read()

        assertThat(result.ids()).containsExactly(listOf("coffee", "pay"), listOf("lunch", "bread")).inOrder()
        assertThat(result.days.map { it.start }).containsExactly(at(15, 0), at(14, 0)).inOrder()
        assertThat(result.days.map { it.total }).containsExactly(BigDecimal("96.50"), BigDecimal("-15.00")).inOrder()
        assertThat(result.hasMore).isFalse()
    }

    @Test
    fun `in another time zone the same moments belong to other days`() = runTest {
        // Half past eleven in the evening and half an hour past midnight in London
        spend("late", "10", at(14, 23, 30))
        spend("early", "1", at(15, 0, 30))

        val london = read(zone = utc)
        assertThat(london.ids()).containsExactly(listOf("early"), listOf("late")).inOrder()
        assertThat(london.days.map { it.total }).containsExactly(BigDecimal("-1"), BigDecimal("-10")).inOrder()

        // In Auckland both are at noon on the 15th, in Honolulu both in the afternoon of the 14th
        for ((id, day) in listOf("Pacific/Auckland" to 15, "Pacific/Honolulu" to 14)) {
            val zone = TimeZone.getTimeZone(id)
            val there = read(zone = zone)
            assertThat(there.ids()).containsExactly(listOf("early", "late"))
            assertThat(there.days.single().start).isEqualTo(at(day, 0, zone = zone))
            assertThat(there.days.single().total).isEqualTo(BigDecimal("-11"))
        }
    }

    @Test
    fun `a day on which the clocks change is still one day`() = runTest {
        val berlin = TimeZone.getTimeZone("Europe/Berlin")
        // On 29 March 2026 the day has 23 hours, on 25 October 25
        for ((month, day) in listOf(Calendar.MARCH to 29, Calendar.OCTOBER to 25)) {
            store.transactions.clear()
            spend("first", "1", at(day, 0, 0, berlin, month))
            spend("last", "2", at(day, 23, 59, berlin, month))
            spend("day after", "4", at(day + 1, 0, 0, berlin, month))
            spend("day before", "8", at(day - 1, 23, 59, berlin, month))

            val result = read(zone = berlin)

            assertThat(result.ids()).containsExactly(listOf("day after"), listOf("last", "first"), listOf("day before")).inOrder()
            assertThat(result.days[1].total).isEqualTo(BigDecimal("-3"))
        }
    }

    @Test
    fun `money that moved between wallets is in no total`() = runTest {
        spend("lunch", "10", at(15, 12))
        put("saved", TransactionType.TRANSFER, "50", from = "cash", to = "bank", time = at(15, 11), arrived = "50")
        put("moved", TransactionType.TRANSFER, "70", from = "cash", to = "bank", time = at(14, 11), arrived = "70")

        val result = read()

        assertThat(result.days[0].total).isEqualTo(BigDecimal("-10"))
        assertThat(result.days[1].total).isNull()
        with(result.days[1].rows.single()) {
            assertThat(isInOrOut).isFalse()
            assertThat(fromWalletName).isEqualTo("cash")
            assertThat(toWalletName).isEqualTo("bank")
        }
    }

    @Test
    fun `the list of one wallet sees transfers as money in and out, in its own currency`() = runTest {
        put("to trip", TransactionType.TRANSFER, "100", from = "cash", to = "trip", time = at(15, 9), arrived = "48")
        spend("museum", "8", at(15, 10), from = "trip")
        spend("lunch", "10", at(15, 11))

        val trip = read(TransactionFilter(walletId = "trip"))
        assertThat(trip.ids()).containsExactly(listOf("museum", "to trip"))
        assertThat(trip.days.single().total).isEqualTo(BigDecimal("40"))
        assertThat(trip.unit.symbol).isEqualTo(store.wallets.getValue("trip").currencySymbol)
        assertThat(trip.rows.last().item.isIncoming).isTrue()
        assertThat(trip.rows.last().item.amountInWallet).isEqualTo(BigDecimal("48"))

        val cash = read(TransactionFilter(walletId = "cash"))
        assertThat(cash.days.single().total).isEqualTo(BigDecimal("-110"))
        assertThat(cash.rows.last().isInOrOut).isTrue()
    }

    @Test
    fun `other currencies are converted for the total, and without a rate there is none`() = runTest {
        spend("museum", "8", at(15, 10), from = "trip") // 8 EUR are 16 USD
        spend("lunch", "10", at(15, 11))
        spend("strange", "5", at(14, 10), from = "odd")
        spend("bread", "2", at(14, 9))

        val result = read()

        assertThat(result.days[0].total?.compareTo(BigDecimal("-26"))).isEqualTo(0)
        // Rather no number than one that silently lacks something
        assertThat(result.days[1].total).isNull()
    }

    @Test
    fun `a transfer into another currency says what arrived`() = runTest {
        put("change", TransactionType.TRANSFER, "100", from = "cash", to = "trip", arrived = "48")
        put("plain", TransactionType.TRANSFER, "5", from = "cash", to = "bank", arrived = "5")

        val rows = read().rows.associateBy { it.id }

        assertThat(rows.getValue("change").arrivedUnit).isEqualTo(store.wallets.getValue("trip").unit)
        assertThat(rows.getValue("plain").arrivedUnit).isNull()
        // Seen from where it arrived, that amount is the one that is shown anyway
        assertThat(read(TransactionFilter(walletId = "trip")).rows.single().arrivedUnit).isNull()
    }

    @Test
    fun `what has a photo says so`() = runTest {
        spend("receipt", "10", at(15, 12))
        spend("lunch", "3", at(15, 11))

        assertThat(read().rows.filter { it.hasPhoto }.map { it.id }).containsExactly("receipt")
    }

    @Test
    fun `a transfer is seen from a wallet that still exists`() = runTest {
        put("from deleted", TransactionType.TRANSFER, "10", from = "gone", to = "trip", arrived = "9")
        put("both deleted", TransactionType.TRANSFER, "10", from = "gone", to = "gone too", arrived = "10")

        val rows = read().rows.associateBy { it.id }

        with(rows.getValue("from deleted")) {
            assertThat(item.currentWalletId).isEqualTo("trip")
            assertThat(item.amountInWallet).isEqualTo(BigDecimal("9"))
            assertThat(fromWalletName).isNull()
            assertThat(toWalletName).isEqualTo("trip")
        }
        with(rows.getValue("both deleted")) {
            assertThat(fromWalletName).isNull()
            assertThat(toWalletName).isNull()
        }
    }

    @Test
    fun `the last day has no total as long as some of it may be missing`() = runTest {
        (1..6).forEach { spend("t$it", "1", at(16 - (it + 1) / 2, 23 - it)) }

        val some = read(limit = 3)
        assertThat(some.hasMore).isTrue()
        assertThat(some.ids()).containsExactly(listOf("t1", "t2"), listOf("t3")).inOrder()
        assertThat(some.days.map { it.total }).containsExactly(BigDecimal("-2"), null).inOrder()

        val all = read(limit = 10)
        assertThat(all.hasMore).isFalse()
        assertThat(all.days.map { it.total }).containsExactly(BigDecimal("-2"), BigDecimal("-2"), BigDecimal("-2"))
    }

    @Test
    fun `a single one is the same as its line in the list of all wallets`() = runTest {
        put("receipt", TransactionType.TRANSFER, "10", from = "cash", to = "trip", arrived = "5")
        spend("other", "3", at(16, 9))
        val line = list(TransactionFilter(), zone = utc).first().rows.single { it.id == "receipt" }
        assertThat(list.single("receipt").first()).isEqualTo(line)
        assertThat(list.single("nothing").first()).isNull()
    }

    @Test
    fun `a split transaction is one line, and counts with the parts the list is about`() = runTest {
        spend("market", "55.00", at(15, 12))
        spend("bus", "2.00", at(15, 11))
        store.transactions["market"] = store.transactions.getValue("market").copy(
            parts = listOf(TransactionPart("food", BigDecimal("40.00")), TransactionPart("home", BigDecimal("15.00")))
        )

        val all = read()
        assertThat(all.rows.map { it.id }).containsExactly("market", "bus").inOrder()
        assertThat(all.rows.first().item.partCategories).containsExactly(food, null).inOrder()
        assertThat(all.rows.map { it.countedAmount }).containsExactly(null, null)
        assertThat(all.days.single().total).isEqualTo(BigDecimal("-57.00"))

        val ofHome = read(TransactionFilter(categoryIds = setOf("home")))
        assertThat(ofHome.rows.single().countedAmount).isEqualTo(BigDecimal("15.00"))
        assertThat(ofHome.days.single().total).isEqualTo(BigDecimal("-15.00"))
        assertThat(read(TransactionFilter(categoryIds = setOf("food"), walletId = "cash")).days.single().total).isEqualTo(BigDecimal("-42.00"))
    }
}
