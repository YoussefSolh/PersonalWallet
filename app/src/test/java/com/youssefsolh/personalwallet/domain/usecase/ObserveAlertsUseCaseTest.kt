package com.youssefsolh.personalwallet.domain.usecase

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What stands in the list behind the bell. */
@OptIn(ExperimentalCoroutinesApi::class)
class ObserveAlertsUseCaseTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val store = InMemoryWalletStore()
    private val settings = FakeReminderStore()
    private val marks = FakeAlertStore()
    private var budgets = emptyList<BudgetStatus>()

    private val cards = CardBillAlerts(
        CardRemindersUseCase(
            ObserveCardUseCase(store.walletRepository, store.transactionRepository, store.recurringRepository, mockk()),
            store.transactionRepository, settings, marks
        )
    )
    private val bills = BillAlerts(
        GetUpcomingUseCase(
            store.recurringRepository, mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) },
            store.walletRepository, FakeDailyWork()
        )
    )
    private val debts = DebtAlerts(store.personDebtRepository, store.currencyRepository, settings)
    private val circleStore = FakeCircles()
    private val circles = CircleAlerts(circleStore, store.currencyRepository, settings)
    private val tight = BudgetAlerts(
        mockk { coEvery { getBudgets() } answers { flowOf(budgets.map { it.budget }) } },
        store.walletRepository,
        mockk { coEvery { this@mockk.invoke(any()) } answers { Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), budgets)) } }
    )
    private val observe = ObserveAlertsUseCase(setOf(cards, bills, debts, circles, tight), marks)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("bank", "0")
    }

    private suspend fun alerts(at: String, of: ObserveAlertsUseCase = observe): Alerts = of({ time.at(at) }).first { !it.isLoading }

    /** Without the numbers of days, which nobody can read. */
    private suspend fun keys(at: String) = alerts(at).list.map { "${it.key.substringBeforeLast('/')} ${java.time.LocalDate.ofEpochDay(it.day)}" }

    private fun card() {
        store.addWallet("visa", "0")
        store.wallets["visa"] = store.wallets.getValue("visa").copy(
            kind = WalletKind.CARD, statementDay = 5, dueDay = 20, openingBalance = BigDecimal(-80), createdAt = time.at("2026-03-01")
        )
    }

    private val march5 get() = LocalDays.number(time.at("2026-03-05"))

    @Test
    fun `the bill of a card comes when it is made, and again on each day of its plan`() = runTest {
        card()
        assertThat(keys("2026-03-05T12:00")).isEmpty()
        assertThat(keys("2026-03-10T12:00")).containsExactly("card/visa/$march5 2026-03-06")
        marks.clear(alerts("2026-03-10T12:00").list.map { it.key })
        assertThat(keys("2026-03-16T12:00")).isEmpty()
        assertThat(keys("2026-03-17T00:01")).containsExactly("card/visa/$march5 2026-03-17")
        assertThat(keys("2026-03-20T12:00")).containsExactly("card/visa/$march5 2026-03-20")
        // It stays until it is paid or cleared
        assertThat(keys("2026-04-02T12:00")).containsExactly("card/visa/$march5 2026-03-21")
        settings.update { it.copy(card = CardReminderPlan(isOn = false)) }
        assertThat(keys("2026-04-02T12:00")).isEmpty()
    }

    @Test
    fun `bills that wait and debts that are due are there until they are answered`() = runTest {
        fun rule(id: String, asksFirst: Boolean) = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "c",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at("2026-03-10"), asksFirst = asksFirst
        )
        store.recurring["power"] = rule("power", asksFirst = true)
        store.personDebts["ana"] = PersonDebt(
            id = "ana", person = "Ana", direction = DebtDirection.LENT, amount = BigDecimal("50"), currency = "USD",
            date = time.at("2026-01-01"), dueDate = time.at("2026-03-15")
        )
        assertThat(keys("2026-03-12T12:00")).containsExactly("bill/power 2026-03-10")
        settings.update { ReminderSettings(daysBefore = 3) }
        assertThat(keys("2026-03-12T12:00")).containsExactly("debt/ana 2026-03-12", "bill/power 2026-03-10").inOrder()
        assertThat(keys("2026-03-15T12:00")).contains("debt/ana 2026-03-15")
        assertThat(keys("2026-03-30T12:00")).contains("debt/ana 2026-03-16")
    }

    @Test
    fun `a budget that was cleared comes back when it is overspent`() = runTest {
        fun status(spent: String) = BudgetStatus(
            Budget(id = "food", categoryId = "c", amount = BigDecimal("100"), currency = "USD"), null, BigDecimal("100"), BigDecimal(spent),
            start = time.at("2026-03-01"), end = time.at("2026-03-31")
        )
        budgets = listOf(status("90"))
        val close = alerts("2026-03-15T12:00").list.single()
        assertThat(close.day).isEqualTo(LocalDays.number(time.at("2026-03-15")))
        marks.clear(listOf(close.key))
        assertThat(alerts("2026-03-16T12:00").list).isEmpty()
        budgets = listOf(status("101"))
        assertThat(alerts("2026-03-16T12:00").list).hasSize(1)
    }

    @Test
    fun `accounts with too little, interest to enter and debit cards that expire`() = runTest {
        store.wallets["bank"] = store.wallets.getValue("bank").copy(lowBalance = BigDecimal("100"))
        store.wallets["savings"] = store.wallets.getValue("bank").copy(
            id = "savings", lowBalance = null, openingBalance = BigDecimal("1000"), balance = BigDecimal("1000"), createdAt = time.at("2026-01-01"),
            accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("3"), interestEvery = InterestPeriod.MONTH, interestDay = 1
        )
        val card = DebitCard(id = "debit", walletId = "bank", name = "Debit", expiry = 202604)
        val accounts = ObserveAlertsUseCase(
            setOf(
                LowBalanceAlerts(ObserveLowBalancesUseCase(store.walletRepository)),
                InterestAlerts(ObserveInterestUseCase(store.walletRepository, store.transactionRepository)),
                CardExpiryAlerts(mockk { coEvery { observe() } returns flowOf(listOf(card, card.copy(id = "blocked", isActive = false))) })
            ),
            marks
        )
        fun day(text: String) = LocalDays.number(time.at(text))
        assertThat(alerts("2026-03-30T12:00", accounts).list.map { it.key })
            .containsExactly("low/bank", "interest/savings/${day("2026-03-01")}").inOrder()
        assertThat(alerts("2026-03-31T12:00", accounts).list.map { it.key }).contains("expiry/debit/${day("2026-03-31")}")
        // The last day is still a good one
        assertThat(alerts("2026-04-30T12:00", accounts).list.map { it.key }).contains("expiry/debit/${day("2026-03-31")}")
        assertThat(alerts("2026-05-02T12:00", accounts).list.map { it.key }).contains("expiry/debit/${day("2026-05-01")}")
        store.wallets["bank"] = store.wallets.getValue("bank").copy(balance = BigDecimal("100"))
        assertThat(alerts("2026-03-30T12:00", accounts).list.map { it.key }).doesNotContain("low/bank")
    }

    @Test
    fun `a list that is still followed on the next day is worked out for that day`() = runTest {
        card()
        store.personDebts["ana"] = PersonDebt(
            id = "ana", person = "Ana", direction = DebtDirection.LENT, amount = BigDecimal("50"), currency = "USD",
            date = time.at("2026-01-01"), dueDate = time.at("2026-03-20")
        )
        val expiring = CardExpiryAlerts(
            mockk { coEvery { observe() } returns flowOf(listOf(DebitCard(id = "debit", walletId = "bank", name = "Debit", expiry = 202603))) }
        )
        var now = time.at("2026-03-19T20:00")
        val seen = mutableListOf<Alerts>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            ObserveAlertsUseCase(setOf(cards, debts, expiring), marks)({ now }).filter { it.isComplete }.collect { seen += it }
        }
        fun days() = seen.last().list.associate { it.key.substringBefore('/') to java.time.LocalDate.ofEpochDay(it.day).toString() }
        assertThat(days()).containsExactly("card", "2026-03-17", "expiry", "2026-03-01")
        // Nothing but a mark is changed
        now = time.at("2026-03-20T09:00")
        marks.markSeen(listOf("something"))
        assertThat(days()).containsExactly("card", "2026-03-20", "expiry", "2026-03-01", "debt", "2026-03-20")
        assertThat(seen.last().day).isEqualTo(LocalDays.number(now))
        assertThat((seen.last().list.first { it.subject is Alert.Subject.Debt }.subject as Alert.Subject.Debt).daysLeft).isEqualTo(0)
        now = time.at("2026-04-01T09:00")
        marks.markSeen(listOf("something else"))
        assertThat(days()).containsEntry("expiry", "2026-04-01")
    }

    @Test
    fun `a savings circle is there from its day on, and again on the next one, until it is paid`() = runTest {
        val start = LocalDays.number(time.at("2026-03-10"))
        val payment = CirclePayment("p", "c", "me", 1, CirclePaymentDirection.PAID_IN, BigDecimal.TEN, start)
        circleStore.insert(
            SavingsCircle("c", "Family", "USD", BigDecimal.TEN, RecurrenceFrequency.MONTHLY, start, rounds = 3),
            listOf(CircleMember("me", "c", "", isMe = true, place = 2))
        )
        assertThat(keys("2026-03-09T12:00")).isEmpty()
        assertThat(keys("2026-03-10T12:00")).containsExactly("circle/c/PAY_IN/1 2026-03-10")
        marks.clear(alerts("2026-03-10T12:00").list.map { it.key })
        assertThat(keys("2026-03-10T12:00")).isEmpty()
        assertThat(keys("2026-03-15T12:00")).containsExactly("circle/c/PAY_IN/1 2026-03-11")
        circleStore.insertPayments(listOf(payment))
        assertThat(keys("2026-03-15T12:00")).isEmpty()
        assertThat(keys("2026-04-10T12:00")).containsExactly("circle/c/PAY_IN/2 2026-04-10", "circle/c/GET_POT/2 2026-04-10")
    }

    @Test
    fun `it knows what is new`() = runTest {
        card()
        assertThat(alerts("2026-03-17T12:00").list.single().isNew).isTrue()
        marks.markSeen(alerts("2026-03-17T12:00").list.map { it.key })
        assertThat(alerts("2026-03-17T12:00").list.single().isNew).isFalse()
        assertThat(alerts("2026-03-20T12:00").list.single().isNew).isTrue()
    }

    @Test
    fun `a part that fails keeps nobody from seeing the others, and nothing is forgotten`() = runTest {
        card()
        val broken = object : AlertSource {
            override fun observe(now: () -> Long): Flow<List<Alert>> = flow { throw IllegalStateException("broken") }
        }
        val some = ObserveAlertsUseCase(setOf(cards, broken), marks)
        val found = alerts("2026-03-17T12:00", some)
        assertThat(found.list).hasSize(1)
        assertThat(found.isComplete).isFalse()
        assertThat(alerts("2026-03-17T12:00").isComplete).isTrue()

        marks.clear(listOf("budget/of-the-broken-part"))
        assertThat(runCatching { some.tidyUp(time.at("2026-03-17T12:00")) }.isFailure).isTrue()
        assertThat(marks.marks.value.cleared).isNotEmpty()
        observe.tidyUp(time.at("2026-03-17T12:00"))
        assertThat(marks.marks.value.cleared).isEmpty()
    }
}
