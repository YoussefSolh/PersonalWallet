package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.of
import com.youssefsolh.personalwallet.presentation.planning.BillUiState
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetUiState
import com.youssefsolh.personalwallet.presentation.planning.PlanningDebt
import com.youssefsolh.personalwallet.presentation.planning.PlanningPart
import com.youssefsolh.personalwallet.presentation.planning.PlanningUiState
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.Backlog
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

/** Budgets, bills, debts and reminders for the pictures. The month starts on the 25th. */
object PlanningSampleData {

    /** 15 March 2026, 10:30 UTC, a Sunday. */
    private const val NOW = SampleData.NOW
    private const val DAY = LocalDays.DAY_MILLIS

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    val periods = Periods(monthStartDay = 25, zone = utc, firstDayOfWeek = Calendar.MONDAY)

    private fun category(id: String, name: String, icon: String, color: String, type: TransactionType = TransactionType.EXPENSE) =
        Category(id = id, name = name, icon = icon, color = color, type = type, isDefault = true, createdAt = NOW, updatedAt = NOW)

    private val groceries = category("expense_groceries", "Groceries", "🛒", "#43A047")
    private val restaurants = category("expense_restaurants", "Restaurants", "🍽️", "#FB8C00")
    private val fuel = category("expense_fuel", "Fuel", "⛽", "#6D4C41")
    private val hobbies = Category("c-hobbies", "Hobbies", "🎨", "#009688", TransactionType.EXPENSE, isCustom = true)
    private val rent = category("expense_rent", "Rent", "🏠", "#8E24AA")
    private val utilities = category("expense_utilities", "Utilities", "💡", "#F9A825")
    private val salary = category("income_salary", "Salary", "💼", "#2E7D32", TransactionType.INCOME)
    private val transfer = category("transfer", "Transfer", "🔁", "#607D8B", TransactionType.TRANSFER)

    private val usd = SampleData.usd.unit
    private fun wallet(id: String, name: String, balance: String) = Wallet(
        id = id, name = name, balance = BigDecimal(balance), currencySymbol = usd.symbol, createdAt = NOW, updatedAt = NOW
    )
    private val account = wallet("w1", "Everyday account", "2450.75")
    private val holiday = wallet("w2", "Holiday", "640.00")

    private fun budget(
        category: Category?,
        amount: String,
        spent: String,
        carriedOver: String = "0",
        period: BudgetPeriod = BudgetPeriod.MONTH
    ): BudgetStatus {
        val budget = Budget(
            id = "b-${category?.id}", categoryId = category?.id ?: Budget.ALL_SPENDING, amount = BigDecimal(amount), currency = "USD",
            createdAt = NOW, updatedAt = NOW, period = period, startDate = NOW + 5 * DAY, carriesOver = carriedOver != "0"
        )
        val range = periods.of(budget, NOW)
        return BudgetStatus(
            budget = budget, category = category, limit = BigDecimal(amount) + BigDecimal(carriedOver), spent = BigDecimal(spent),
            carriedOver = BigDecimal(carriedOver), start = range.start, end = range.end, daysLeft = periods.daysLeft(range, NOW)
        )
    }

    private val statuses = listOf(
        budget(restaurants, "150.00", spent = "182.40"),
        budget(fuel, "60.00", spent = "51.20", period = BudgetPeriod.TWO_WEEKS),
        budget(groceries, "400.00", spent = "312.75", carriedOver = "35.50"),
        budget(null, "1800.00", spent = "1264.90"),
        budget(hobbies, "20.00", spent = "0.00", period = BudgetPeriod.WEEK, carriedOver = "-4.80")
    )

    val budgets = BudgetsUiState(overview = GetBudgetStatusUseCase.Budgets("USD", usd, statuses))

    val newBudget = EditBudgetUiState(
        category = groceries, categories = listOf(groceries), amount = "400", period = BudgetPeriod.TWO_WEEKS,
        startDate = NOW + 5 * DAY, carriesOver = true, unit = usd, periods = periods, now = NOW, isLoading = false
    )

    val editBudget = EditBudgetUiState(
        isEditMode = true, existing = statuses[3].budget, isForAllSpending = true, amount = "1800.00",
        unit = usd, periods = periods, now = NOW, isLoading = false
    )

    private fun rule(
        id: String,
        description: String,
        category: Category,
        amount: String,
        date: Long,
        change: RecurringTransaction.() -> RecurringTransaction = { this }
    ): RecurringRow {
        val rule = RecurringTransaction(
            id = id, amount = BigDecimal(amount), type = category.type, description = description, categoryId = category.id,
            fromWalletId = account.id.takeIf { category.type != TransactionType.INCOME },
            toWalletId = when (category.type) {
                TransactionType.INCOME -> account.id
                TransactionType.TRANSFER -> holiday.id
                TransactionType.EXPENSE -> null
            },
            frequency = RecurrenceFrequency.MONTHLY, startDate = date, createdAt = NOW, updatedAt = NOW
        ).change()
        val wallets = listOf(account, holiday).associateBy { it.id }
        return RecurringRow(
            rule = rule, category = category, fromWallet = wallets[rule.fromWalletId], toWallet = wallets[rule.toWalletId],
            openDates = if (rule.isWaiting(NOW, from = null, work = DailyWorkTimes())) rule.openDates(until = NOW).size else 0,
            daysLeft = (LocalDays.number(rule.nextDate, utc) - LocalDays.number(NOW, utc)).toInt()
        )
    }

    // The sample rules are read once, in the time zone of the pictures
    val afterLongTime by lazy { recurring.copy(backlog = Backlog(dates = 14, lastWork = NOW - 200 * DAY, today = NOW)) }

    val recurring by lazy {
        RecurringListUiState(
            due = listOf(
                rule("r1", "Electricity", utilities, "84.20", NOW - 35 * DAY) { copy(asksFirst = true) },
                rule("r2", "", rent, "1200.00", NOW) { copy(asksFirst = true) }
            ),
            next = listOf(
                rule("r3", "Phone", utilities, "25.00", NOW + 3 * DAY) { copy(asksFirst = true, endDate = NOW + 300 * DAY) },
                rule("r4", "", salary, "3200.00", NOW + 10 * DAY),
                rule("r5", "", transfer, "150.00", NOW + 11 * DAY)
            ),
            paused = listOf(
                rule("r6", "Gym", hobbies, "35.00", NOW + 5 * DAY) { copy(isPaused = true) },
                rule("r7", "Loan", rent, "90.00", NOW - 60 * DAY) { copy(nextIndex = 2, endDate = NOW - 20 * DAY) }
            ),
            isLoading = false
        )
    }

    val editRecurring by lazy {
        EditRecurringUiState(
            amount = "84.20", description = "Electricity", categoryId = utilities.id, walletId = account.id, nextDate = NOW + 5 * DAY,
            categories = listOf(utilities), wallets = listOf(account, holiday), isEditMode = true, asksFirst = true,
            endDate = NOW + 300 * DAY, isLoading = false
        )
    }

    val bill by lazy {
        BillUiState(row = recurring.due.first(), index = 0, amount = "84.20", date = NOW - 35 * DAY, isLoading = false)
    }

    private val debitCard = DebitCard("visa", account.id, "Visa debit", 202811)

    val editRecurringWithCard by lazy { editRecurring.copy(debitCards = listOf(debitCard), debitCardId = debitCard.id) }

    val editRecurringWithCardOff by lazy {
        editRecurring.copy(unusableCard = debitCard.copy(isActive = false), debitCardId = debitCard.id)
    }

    val billWithCard by lazy { bill.copy(row = bill.row?.copy(debitCard = debitCard)) }

    private fun debt(person: String, direction: DebtDirection, amount: String, daysLeft: Int?) = PlanningDebt(
        item = PersonDebtWithPayments(
            PersonDebt(
                id = person, person = person, direction = direction, amount = BigDecimal(amount), currency = "USD",
                date = NOW - 30 * DAY, dueDate = daysLeft?.let { NOW + it * DAY }, createdAt = NOW, updatedAt = NOW
            )
        ),
        unit = usd,
        daysLeft = daysLeft
    )

    val planning by lazy {
        PlanningUiState(
            budgets = PlanningPart(statuses.take(3), isLoading = false),
            budgetUnit = usd,
            bills = PlanningPart(recurring.rows.take(3), isLoading = false),
            debts = PlanningPart(
                listOf(
                    debt("Sam", DebtDirection.LENT, "75.00", daysLeft = -2),
                    debt("Maya", DebtDirection.BORROWED, "300.00", daysLeft = 20),
                    debt("Omar", DebtDirection.LENT, "15.50", daysLeft = null)
                ),
                isLoading = false
            )
        )
    }

    val planningEmpty = PlanningUiState(
        budgets = PlanningPart(isLoading = false),
        bills = PlanningPart(isLoading = false),
        debts = PlanningPart(isLoading = false)
    )

    val reminders = ReminderSettingsUiState(
        settings = ReminderSettings(daysBefore = 3, evening = true),
        blockedKinds = setOf(ReminderKind.DEBTS),
        isAppLockOn = true
    )

    val remindersBlocked = ReminderSettingsUiState(settings = ReminderSettings(), isBlocked = true)

    val remindersRefused = remindersBlocked.copy(wasRefused = true)
}
