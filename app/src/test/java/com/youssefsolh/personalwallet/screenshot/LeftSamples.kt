package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.left.Finances
import com.youssefsolh.personalwallet.domain.left.LeftCalculator
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.NextPayDay
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PossiblePay
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.CardChange
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import java.math.BigDecimal

/**
 * The plans of one household ten days before pay day, for the pictures of what is left. The app's own
 * code works the number out, so that the pictures show lines that add up.
 */
object LeftSamples {
    /** 15 March 2026, a Sunday. */
    private const val NOW = SampleData.NOW
    private const val DAY = LocalDays.DAY_MILLIS

    private val categories = HomeSamples.categories.associateBy { it.id }
    private val lira = Currency("LBP", "Lebanese Pound", "ل.ل", exchangeRateToDefault = BigDecimal.ZERO, decimals = 0)

    private val account = SampleData.wallets[0]
    private val trip = SampleData.wallets[2]
    private val cash = SampleData.wallets[3]
    private val goal = Wallet(
        id = "g1", name = "🏔️ Summer in Norway", balance = BigDecimal("1250.00"), currencySymbol = "$", kind = WalletKind.SAVINGS
    )
    private val stall = Wallet(
        id = "w5", name = "Market stall", balance = BigDecimal("312.40"), currencySymbol = "$", isInTotal = false
    )
    private val oldAccount = Wallet(
        id = "w6", name = "Old account", balance = BigDecimal("1500000"), currency = "LBP", currencySymbol = "ل.ل", currencyDecimals = 0
    )

    private fun rule(
        id: String,
        description: String,
        amount: String,
        category: String,
        inDays: Int,
        every: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        asksFirst: Boolean = false,
        from: String? = account.id,
        to: String? = null
    ) = RecurringTransaction(
        id = id, amount = BigDecimal(amount), description = description, categoryId = category, frequency = every,
        type = if (from == null) TransactionType.INCOME else if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER,
        fromWalletId = from, toWalletId = to, startDate = NOW + inDays * DAY, asksFirst = asksFirst
    )

    private val salary = rule("salary", "", "3200.00", "income_salary", inDays = 10, from = null, to = account.id)
    private val sideJob = rule(
        "side", "Side job", "180.00", "income_freelance", inDays = 12, RecurrenceFrequency.EVERY_TWO_WEEKS, from = null, to = account.id
    )
    private val rules = listOf(
        rule("power", "Electricity", "84.20", "expense_utilities", inDays = -7, asksFirst = true),
        rule("cleaning", "Cleaning", "30.00", "expense_home", inDays = 1, RecurrenceFrequency.WEEKLY),
        rule("phone", "Phone", "25.00", "expense_internet", inDays = 3),
        rule("rent", "", "1200.00", "expense_rent", inDays = 5),
        rule("train", "Train tickets", "54.00", "expense_travel", inDays = 6, from = trip.id),
        rule("save", "", "150.00", SystemCategories.TRANSFER, inDays = 7, to = goal.id),
        rule("benefit", "Child benefit", "200.00", "income_other", inDays = 5, from = null, to = account.id),
        salary,
        sideJob
    )
    private val maya = PersonDebtWithPayments(
        PersonDebt(
            id = "maya", person = "Maya", direction = DebtDirection.BORROWED, amount = BigDecimal("120.00"), currency = "USD",
            date = NOW - 30 * DAY, dueDate = NOW + 7 * DAY
        )
    )

    /** Groceries, fuel and hobbies have something left, restaurants are overspent. */
    private val budgets: List<BudgetStatus> = PlanningSampleData.budgets.overview!!.budgets.filterNot { it.budget.isForAllSpending }

    private val finances by lazy {
        Finances(
            now = NOW,
            wallets = listOf(account, trip, cash, goal, stall),
            currencies = listOf(SampleData.usd, SampleData.eur, lira),
            categories = categories.values.toList(),
            rules = rules,
            debts = listOf(maya),
            budgets = budgets,
            periods = PlanningSampleData.periods
        )
    }
    private val today by lazy { LocalDays.number(NOW) }

    private fun overview(finances: Finances, payDay: NextPayDay? = NextPayDay(today + 10, salary)) = LeftOverview(
        today = today,
        left = payDay?.let { LeftCalculator(finances).until(it) },
        payDay = payDay?.let { PayDay.Income(salary.id) },
        incomes = listOf(salary, sideJob).map { PossiblePay(it, categories[it.categoryId], account, LocalDays.number(it.startDate)) },
        monthStartDay = 25,
        hasPlans = true
    )

    val left by lazy { overview(finances) }

    /** With a card whose bill is due before pay day, and one that nobody has given any days. */
    val withCards by lazy {
        val store = CardSamples.withoutDays.card.copy(id = "store", name = "Store card")
        val changes = mapOf("card" to CardSamples.openChanges, "store" to listOf(CardChange(today, BigDecimal("-35.00"))))
        overview(finances.copy(wallets = finances.wallets + CardSamples.open.card + store, cards = changes))
    }

    /** The money is not enough, and something is not known. */
    val missing by lazy {
        overview(
            finances.copy(
                wallets = listOf(account.copy(balance = BigDecimal("1250.75")), cash, goal, oldAccount),
                rules = rules.filter { it.id in setOf("rent", "power", "benefit") },
                debts = emptyList()
            )
        )
    }

    /** Only one day is left, and it is all for today. */
    val lastDay by lazy { overview(finances.copy(budgets = emptyList(), debts = emptyList()), NextPayDay(today + 1, salary)) }

    /** The pay is due, but nobody has added it yet. */
    val payDue by lazy {
        val due = salary.copy(startDate = NOW, asksFirst = true, toWalletId = cash.id)
        val changed = finances.copy(
            wallets = listOf(cash), rules = listOf(rules.first().copy(fromWalletId = cash.id), due), debts = emptyList(),
            budgets = emptyList()
        )
        overview(changed, NextPayDay(today, due))
    }

    /** Pay day is not known yet. */
    val question by lazy { overview(finances, payDay = null) }

    val questionWithoutIncomes by lazy { question.copy(incomes = emptyList(), monthStartDay = 1) }

    /** One budget inside another one, both inside the one for all spending. The calendar month goes on after pay day. */
    val budgetsInside by lazy {
        fun status(category: String, limit: String, spent: String) = BudgetStatus(
            budget = Budget(id = "in-$category", categoryId = category, amount = BigDecimal(limit), currency = "USD"),
            category = categories[category], limit = BigDecimal(limit), spent = BigDecimal(spent)
        )
        overview(
            finances.copy(
                rules = rules.filter { it.id in setOf("phone", "power") },
                debts = emptyList(),
                budgets = listOf(
                    status(Budget.ALL_SPENDING, "1800.00", spent = "964.90"),
                    status("expense_food", "600.00", spent = "281.00"),
                    status("expense_restaurants", "150.00", spent = "65.00")
                ),
                periods = Periods(monthStartDay = 1)
            )
        )
    }
}
