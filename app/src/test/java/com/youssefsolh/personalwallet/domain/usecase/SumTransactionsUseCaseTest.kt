package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class SumTransactionsUseCaseTest {

    private val store = InMemoryWalletStore()
    private val sums = SumTransactionsUseCase(store.transactionRepository, store.walletRepository, store.currencyRepository)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.3")
        store.addCurrency("XXX", "0")
        store.addWallet("cash", "0", "USD")
        store.addWallet("trip", "0", "EUR")
        store.addWallet("odd", "0", "XXX")
        put("pay", TransactionType.INCOME, "100", to = "cash")
        put("lunch", TransactionType.EXPENSE, "10", from = "cash")
        put("museum", TransactionType.EXPENSE, "1", from = "trip") // 3.33 USD
        put("ticket", TransactionType.EXPENSE, "1", from = "trip")
        put("change", TransactionType.TRANSFER, "50", from = "cash", to = "trip", arrived = "15")
        put("correction", TransactionType.EXPENSE, "7", from = "cash", category = SystemCategories.ADJUSTMENT_EXPENSE)
    }

    private fun put(
        id: String,
        type: TransactionType,
        amount: String,
        from: String? = null,
        to: String? = null,
        arrived: String? = null,
        category: String = "c",
        currency: String = "USD"
    ) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = id, categoryId = category, fromWalletId = from,
            toWalletId = to, timestamp = 100, destinationAmount = arrived?.let { BigDecimal(it) }, originalCurrency = currency
        )
    }

    private fun assertAmount(actual: BigDecimal, expected: String) = assertThat(actual).isEqualTo(BigDecimal(expected))

    @Test
    fun `what came in, went out and moved is added up in the default currency`() = runTest {
        val found = sums(TransactionFilter()).first()

        assertThat(found.count).isEqualTo(6)
        assertAmount(found.moneyIn, "100.00")
        // Each amount is rounded by itself, as in the reports
        assertAmount(found.moneyOut, "23.66")
        assertAmount(found.moved, "50.00")
        assertThat(found.withoutRate).isEmpty()
    }

    @Test
    fun `for one wallet a transfer is money in or out, in the currency of the wallet`() = runTest {
        val trip = sums(TransactionFilter(walletId = "trip")).first()
        assertThat(trip.count).isEqualTo(3)
        assertAmount(trip.moneyIn, "15.00")
        assertAmount(trip.moneyOut, "2.00")
        assertThat(trip.moved.signum()).isEqualTo(0)

        val cash = sums(TransactionFilter(walletId = "cash")).first()
        assertAmount(cash.moneyOut, "67.00")
    }

    @Test
    fun `a list behind a report adds up to the number in the report`() = runTest {
        val report = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository).load(0, 1000)
        val expenses = report.sum(report.rows.filter { it.transaction.type == TransactionType.EXPENSE })

        val found = sums(TransactionFilter(type = TransactionType.EXPENSE, start = 0, end = 1000, onlyInReports = true)).first()

        assertThat(found.moneyOut).isEqualTo(expenses)
        assertThat(found.count).isEqualTo(3)
    }

    @Test
    fun `what has no exchange rate is left out and named`() = runTest {
        put("strange", TransactionType.EXPENSE, "5", from = "odd")
        put("of a deleted wallet", TransactionType.EXPENSE, "2", from = "gone", currency = "EUR")

        val found = sums(TransactionFilter(type = TransactionType.EXPENSE)).first()

        assertAmount(found.moneyOut, "30.33")
        assertThat(found.withoutRate).containsExactly("XXX")
    }

    @Test
    fun `nothing found adds up to nothing`() = runTest {
        val found = sums(TransactionFilter(text = "holiday")).first()

        assertThat(found.count).isEqualTo(0)
        assertThat(listOf(found.moneyIn, found.moneyOut, found.moved).map { it.signum() }).containsExactly(0, 0, 0)
    }

    @Test
    fun `in a list of categories only the parts in them count, as in the report`() = runTest {
        put("market", TransactionType.EXPENSE, "3.01", from = "trip", category = "food")
        store.transactions["market"] = store.transactions.getValue("market").copy(
            parts = listOf(TransactionPart("food", BigDecimal("1.00")), TransactionPart("home", BigDecimal("2.01")))
        )
        val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)

        for (categories in listOf(setOf("food"), setOf("home"), setOf("food", "home"), setOf("c", "home"))) {
            val found = sums(TransactionFilter(type = TransactionType.EXPENSE, categoryIds = categories)).first()
            val report = amounts.load(0, 1000, categories)
            val expenses = report.rows.filter { it.transaction.type == TransactionType.EXPENSE }
            assertThat(found.moneyOut).isEqualTo(report.sum(expenses))
            assertThat(found.count).isEqualTo(report.count(expenses))
        }
        assertAmount(sums(TransactionFilter(walletId = "trip", categoryIds = setOf("home"))).first().moneyOut, "2.01")
        assertAmount(sums(TransactionFilter(walletId = "trip")).first().moneyOut, "5.01")
    }
}
