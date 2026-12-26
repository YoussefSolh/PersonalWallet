package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveGoalsUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val goals = SavingsGoalUseCase(
        store.walletRepository, store.transactionRepository, store.recurringRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        DeleteWalletUseCase(store.walletRepository, store.transactionRepository, store.debitCards, store.runner, store.personDebtRepository), updater, store.runner
    )
    private val periodSettings = FakePeriodSettings()
    private val observe = ObserveGoalsUseCase(
        store.walletRepository, store.transactionRepository, store.currencyRepository, GetPeriodsUseCase(periodSettings)
    )

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.wallets["cash"] = Wallet(id = "cash", name = "Cash", balance = BigDecimal("500"), currency = "USD")
    }

    private fun goal(id: String, saved: String, target: String, date: Long? = null, currency: String = "USD", created: Long = 0L) {
        store.wallets[id] = Wallet(
            id = id, name = "🎯 $id", balance = BigDecimal(saved), openingBalance = BigDecimal(saved), currency = currency,
            kind = WalletKind.SAVINGS, goalAmount = BigDecimal(target), goalDate = date, createdAt = created
        )
    }

    private fun at(day: String): Long = time.at(day)

    private suspend fun overview(now: Long = NOW) = observe { now }.first()

    @Test
    fun `without goals there is nothing to show`() = runTest {
        with(overview()) {
            assertThat(isEmpty).isTrue()
            assertThat(putAside.signum()).isEqualTo(0)
        }
    }

    @Test
    fun `the nearest date comes first and what is reached last`() = runTest {
        goal("later", "0", "100", date = NOW + 300 * DAY)
        goal("reached", "100", "100", date = NOW + 5 * DAY)
        goal("second", "0", "100", created = 2)
        goal("first", "0", "100", created = 1)
        goal("overdue", "10", "100", date = NOW - DAY)
        goal("soon", "0", "100", date = NOW + 20 * DAY)

        val open = overview().open
        assertThat(open.map { it.id }).containsExactly("overdue", "soon", "later", "first", "second", "reached").inOrder()
        assertThat(open.filter { it.isOverdue }.map { it.id }).containsExactly("overdue")
        assertThat(open.filter { it.plan != null }.map { it.id }).containsExactly("soon", "later")
    }

    @Test
    fun `everyday wallets do not count, other currencies are converted`() = runTest {
        goal("dollars", "40", "100")
        goal("euros", "30", "100", currency = "EUR")
        with(overview()) {
            assertThat(putAside.compareTo(BigDecimal("100"))).isEqualTo(0)
            assertThat(defaultCurrency?.code).isEqualTo("USD")
            assertThat(isConverted).isTrue()
            assertThat(find("cash")).isNull()
            assertThat(find("euros")?.saved).isEqualTo(BigDecimal("30"))
        }
        store.wallets.remove("euros")
        assertThat(overview().isConverted).isFalse()
    }

    @Test
    fun `a goal in a currency without a rate is named instead of counted`() = runTest {
        store.addCurrency("XXX", "0")
        goal("dollars", "40", "100")
        goal("strange", "30", "100", currency = "XXX")
        with(overview()) {
            assertThat(putAside.compareTo(BigDecimal("40"))).isEqualTo(0)
            assertThat(leftOut.map { it.name }).containsExactly("strange")
        }
    }

    @Test
    fun `the total says the same about what is put aside`() = runTest {
        goal("open", "40", "100")
        goal("done", "60", "50")
        goals.finish("done", "cash").getOrThrow()
        // As when the transfer that emptied it is deleted
        store.wallets["done"] = store.wallets.getValue("done").copy(balance = BigDecimal("60"))
        val total = TotalBalance.of(store.wallets.values.toList(), store.currencies.values.toList(), store.currencies["USD"])
        assertThat(total.putAside.compareTo(BigDecimal("100"))).isEqualTo(0)
        assertThat(overview().putAside).isEqualTo(total.putAside)
    }

    @Test
    fun `the plan goes by what was put aside in the meantime`() = runTest {
        val id = goals.create(
            GoalDetails(GoalLabel("🏖️", "Holiday"), "USD", BigDecimal("1200"), date = System.currentTimeMillis() + 400 * DAY)
        ).getOrThrow()
        val before = overview(System.currentTimeMillis()).find(id)!!
        val part = before.plan!!.part
        goals.putAside(id, "cash", part).getOrThrow()

        val after = overview(System.currentTimeMillis()).find(id)!!
        assertThat(after.saved.compareTo(part)).isEqualTo(0)
        val plan = after.plan!!
        assertThat(plan.isOnTrack).isTrue()
        // Unless the month is nearly over, this month's part is done now and the next one is the same
        if (before.plan.leftNow != null) {
            assertThat(plan.isDoneForNow).isTrue()
            assertThat(plan.part).isEqualTo(part)
        }
    }

    @Test
    fun `this month is the user's own, also right after another day was chosen`() = runTest(UnconfinedTestDispatcher()) {
        // Twelve months from 10 February. The first 100 came on 5 March, and it is the 15th now
        goal("car", "100", "1200", date = at("2027-02-10") - 1, created = at("2026-02-10"))
        store.transactions["first"] = Transaction(
            id = "first", amount = BigDecimal("100"), type = TransactionType.TRANSFER, description = "",
            categoryId = SystemCategories.TRANSFER, fromWalletId = "cash", toWalletId = "car", timestamp = at("2026-03-05")
        )
        lateinit var shown: GoalsOverview
        backgroundScope.launch { observe { NOW }.collect { shown = it } }
        assertThat(shown.open.single().plan!!.leftNow).isEqualTo(BigDecimal("9.10"))

        periodSettings.setMonthStartDay(10)
        assertThat(shown.open.single().plan!!.leftNow).isEqualTo(BigDecimal("100.00"))
    }

    @Test
    fun `finished goals are kept apart`() = runTest {
        goal("open", "40", "100")
        goal("done", "60", "50")
        goals.finish("done", "cash").getOrThrow()
        with(overview()) {
            assertThat(open.map { it.id }).containsExactly("open")
            assertThat(finished.map { it.id }).containsExactly("done")
            assertThat(finished.single().isFinished).isTrue()
            assertThat(putAside.compareTo(BigDecimal("40"))).isEqualTo(0)
        }
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000

        /** 15 March 2026, 10:30 UTC */
        const val NOW = 1_773_570_600_000L
    }
}
