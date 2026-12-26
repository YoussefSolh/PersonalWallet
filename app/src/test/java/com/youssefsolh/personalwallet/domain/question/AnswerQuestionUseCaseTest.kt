package com.youssefsolh.personalwallet.domain.question

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.FindBiggestEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Calendar
import java.util.TimeZone

/** The answers have to be the numbers of the reports and lists. */
class AnswerQuestionUseCaseTest {

    private val previousZone = TimeZone.getDefault()
    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk()
    private val budgets: BudgetRepository = mockk()
    private val reportAmounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
    private val getReport = GetReportUseCase(reportAmounts, categories)
    private lateinit var answer: AnswerQuestionUseCase

    private val now = millis("2026-03-18")

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    private fun millis(text: String) = day(text) * LocalDays.DAY_MILLIS + LocalDays.DAY_MILLIS / 2

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.8")
        store.addCurrency("XAU", "0")
        store.addWallet("cash", "100", "USD")
        store.addWallet("euros", "80", "EUR")
        store.addWallet("gold", "3", "XAU")
        val all = listOf(category("food"), category("cafes", parent = "food"), category("rent"), category("salary", TransactionType.INCOME))
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(all)
        coEvery { budgets.getBudgets() } returns flowOf(listOf(Budget("b", "food", BigDecimal("50"), "USD")))
        val periods = GetPeriodsUseCase(FakePeriodSettings(firstDay = Calendar.MONDAY))
        answer = AnswerQuestionUseCase(
            SumTransactionsUseCase(store.transactionRepository, store.walletRepository, store.currencyRepository),
            FindBiggestEntryUseCase(store.transactionRepository, store.walletRepository, store.currencyRepository),
            GetBudgetStatusUseCase(budgets, categories, store.currencyRepository, reportAmounts, periods),
            store.transactionRepository, store.walletRepository, store.currencyRepository, categories, store.tagRepository, store.personDebtRepository
        )
    }

    @After
    fun restoreZone() = TimeZone.setDefault(previousZone)

    private fun category(id: String, type: TransactionType = TransactionType.EXPENSE, parent: String? = null) =
        Category(id = id, name = id, icon = "", color = "", type = type, parentId = parent)

    private fun spend(
        id: String, amount: String, on: String, category: String = "food", wallet: String? = "cash", type: TransactionType = TransactionType.EXPENSE,
        description: String = "", tags: List<String> = emptyList(), parts: List<TransactionPart> = emptyList(), currency: String = "USD"
    ) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = description, categoryId = category,
            fromWalletId = wallet.takeIf { type == TransactionType.EXPENSE }, toWalletId = wallet.takeIf { type == TransactionType.INCOME },
            timestamp = millis(on), originalCurrency = currency, tags = tags, parts = parts
        )
    }

    private suspend fun ask(question: Question) = answer(question, now).getOrThrow()

    private val february = QuestionPeriod(day("2026-02-01"), day("2026-02-28"))
    private val march = CalendarDays(now, TimeZone.getTimeZone("UTC"), com.youssefsolh.personalwallet.domain.util.Periods()).month(3)

    @Test
    fun `a sum is that of the report, whatever was split, converted, paid by others or is no spending at all`() = runTest {
        spend("1", "10.01", "2026-02-02")
        spend("2", "8.00", "2026-02-03", wallet = "euros", currency = "EUR")
        spend("3", "30", "2026-02-04", category = "cafes", parts = listOf(TransactionPart("cafes", BigDecimal("10")), TransactionPart("rent", BigDecimal("20"))))
        // Somebody else paid my part
        spend("4", "4", "2026-02-05", wallet = null, currency = "EUR")
        spend("5", "500", "2026-02-06", category = SystemCategories.DEBT_LENT)
        spend("6", "500", "2026-02-06", category = SystemCategories.CIRCLE_PAID_IN)
        spend("7", "500", "2026-02-06", category = SystemCategories.LOAN_REPAID)
        spend("8", "7", "2026-02-07", wallet = "gold", currency = "XAU")
        spend("9", "99", "2026-03-01")

        val report = getReport(LocalDays.start(february.first), LocalDays.end(february.last)).getOrThrow()
        val all = ask(Question(QuestionKind.SUM, period = february)) as QuestionAnswer.Total
        assertThat(all.amount).isEqualTo(report.totalExpense)
        assertThat(all.withoutRate).isEqualTo(report.withoutRate)

        val food = ask(Question(QuestionKind.SUM, categoryId = "food", period = february)) as QuestionAnswer.Total
        assertThat(food.amount).isEqualTo(report.categories.single { it.categoryId == "food" }.totalAmount)
        assertThat(food.amount).isEqualTo(BigDecimal("35.01"))
    }

    @Test
    fun `income, words, tags and a wallet narrow a sum`() = runTest {
        spend("1", "5", "2026-02-02", description = "Taxi home")
        spend("2", "6", "2026-02-02", description = "taxi", wallet = "euros", currency = "EUR")
        spend("3", "7", "2026-02-02", tags = listOf("Rome"))
        spend("4", "1000", "2026-02-02", category = "salary", type = TransactionType.INCOME)

        suspend fun total(question: Question) = (ask(question) as QuestionAnswer.Total).amount
        assertThat(total(Question(QuestionKind.SUM, text = "taxi"))).isEqualTo(BigDecimal("12.50"))
        assertThat(total(Question(QuestionKind.SUM, text = "taxi", walletId = "euros"))).isEqualTo(BigDecimal("6.00"))
        assertThat(total(Question(QuestionKind.SUM, tag = "rome"))).isEqualTo(BigDecimal("7.00"))
        assertThat(total(Question(QuestionKind.SUM, type = TransactionType.INCOME))).isEqualTo(BigDecimal("1000.00"))
        assertThat((ask(Question(QuestionKind.COUNT, type = null)) as QuestionAnswer.Total).count).isEqualTo(4)
    }

    @Test
    fun `an average counts from the first entry to today`() = runTest {
        spend("0", "1", "2026-02-15", category = "rent")
        spend("1", "30", "2026-03-10")
        spend("2", "60", "2026-03-17")
        spend("3", "1000", "2026-03-30")

        val perDay = ask(Question(QuestionKind.AVERAGE, categoryId = "food", period = march, per = AverageStep.DAY)) as QuestionAnswer.Average
        assertThat(perDay.amount).isEqualTo(BigDecimal("5.00"))
        // No whole month any more
        assertThat(perDay.period).isEqualTo(QuestionPeriod(march.first, day("2026-03-18")))
        // Half of February and 18 of 31 days of March
        val perMonth = ask(Question(QuestionKind.AVERAGE, categoryId = "food", per = AverageStep.MONTH)) as QuestionAnswer.Average
        assertThat(perMonth.amount).isEqualTo(BigDecimal("83.28"))
        assertThat(perMonth.period!!.first).isEqualTo(day("2026-02-15"))
        val perEntry = ask(Question(QuestionKind.AVERAGE, categoryId = "food", per = AverageStep.ENTRY)) as QuestionAnswer.Average
        assertThat(perEntry.amount).isEqualTo(BigDecimal("45.00"))
        val none = ask(Question(QuestionKind.AVERAGE, text = "nothing", per = AverageStep.DAY)) as QuestionAnswer.Average
        assertThat(none.amount).isNull()
    }

    @Test
    fun `an average is the same at any time of the day, and in any time zone`() = runTest {
        for (zone in listOf("UTC", "Pacific/Auckland", "America/Los_Angeles", "Africa/Cairo")) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            store.transactions.clear()
            spend("0", "1", "2026-02-15", category = "rent")
            spend("1", "90", "2026-03-10")
            // At noon where the user is
            store.transactions.replaceAll { _, entry -> entry.copy(timestamp = LocalDays.start(LocalDays.number(entry.timestamp, TimeZone.getTimeZone("UTC"))) + LocalDays.DAY_MILLIS / 2) }
            val today = day("2026-03-18")
            for (moment in listOf(LocalDays.start(today), LocalDays.start(today) + LocalDays.DAY_MILLIS / 2, LocalDays.end(today))) {
                val average = answer(Question(QuestionKind.AVERAGE, categoryId = "food", per = AverageStep.MONTH), moment).getOrThrow() as QuestionAnswer.Average
                // 14 of 28 days of February and 18 of 31 days of March
                assertWithMessage("$zone $moment").that(average.amount).isEqualTo(BigDecimal("83.28"))
            }
        }
    }

    @Test
    fun `the largest is found across currencies, and one without a rate is named`() = runTest {
        spend("1", "10", "2026-02-02")
        spend("2", "9", "2026-02-03", wallet = "euros", currency = "EUR")
        spend("3", "7", "2026-02-07", wallet = "gold", currency = "XAU")

        val biggest = ask(Question(QuestionKind.BIGGEST)) as QuestionAnswer.Biggest
        assertThat(biggest.entry!!.transaction.id).isEqualTo("2")
        assertThat(biggest.entry.amount).isEqualTo(BigDecimal("9"))
        assertThat(biggest.entry.inDefault).isEqualTo(BigDecimal("11.25"))
        assertThat(biggest.withoutRate).containsExactly("XAU")
    }

    @Test
    fun `a balance is that of the wallet, of Home or with a person`() = runTest {
        assertThat((ask(Question(QuestionKind.BALANCE, type = null, walletId = "euros")) as QuestionAnswer.Balance).amount).isEqualTo(BigDecimal("80"))
        val all = ask(Question(QuestionKind.BALANCE, type = null)) as QuestionAnswer.Balance
        assertThat(all.amount).isEqualTo(BigDecimal("200.00"))
        assertThat(all.withoutRate).containsExactly("gold")

        store.personDebtRepository.insertDebt(PersonDebt("d", "Omar", DebtDirection.LENT, BigDecimal("20"), "USD", date = now))
        val open = ask(Question(QuestionKind.BALANCE, type = null, person = "omar")) as QuestionAnswer.OpenWithPerson
        assertThat(open.balances.single().owedToUser).isEqualTo(BigDecimal("20"))
    }

    @Test
    fun `only the budget that was asked for answers`() = runTest {
        spend("1", "20", "2026-03-02")
        val food = ask(Question(QuestionKind.BUDGET_LEFT, type = null, categoryId = "food")) as QuestionAnswer.BudgetsLeft
        assertThat(food.budgets.single().remaining).isEqualTo(BigDecimal("30.00"))
        assertThat((ask(Question(QuestionKind.BUDGET_LEFT, type = null)) as QuestionAnswer.BudgetsLeft).budgets).isEmpty()
        assertThat((ask(Question(QuestionKind.BUDGET_LEFT, type = null, categoryId = "cafes")) as QuestionAnswer.BudgetsLeft).budgets).isEmpty()
    }

    @Test
    fun `a month that goes on is compared in the same days as well`() = runTest {
        spend("1", "10", "2026-02-02")
        spend("2", "20", "2026-02-25")
        spend("3", "15", "2026-03-05")
        val answer = ask(Question(QuestionKind.COMPARE, period = march, comparedWith = february.copy(unit = march.unit))) as QuestionAnswer.Comparison
        assertThat(answer.later.amount).isEqualTo(BigDecimal("15.00"))
        assertThat(answer.earlier.amount).isEqualTo(BigDecimal("30.00"))
        assertThat(answer.earlierSoFar!!.amount).isEqualTo(BigDecimal("10.00"))
        val over = ask(Question(QuestionKind.COMPARE, period = february, comparedWith = QuestionPeriod(day("2026-01-01"), day("2026-01-31")))) as QuestionAnswer.Comparison
        assertThat(over.laterSoFar).isNull()
    }
}
