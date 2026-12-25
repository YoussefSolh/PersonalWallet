package com.youssefsolh.personalwallet.domain.left

import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.converted
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.usecase.BacklogRule
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.isGoal
import java.math.BigDecimal

/** Everything that says how much is left, as it is at one moment. */
data class Finances(
    val now: Long,
    val wallets: List<Wallet>,
    val currencies: List<Currency>,
    val categories: List<Category> = emptyList(),
    val rules: List<RecurringTransaction> = emptyList(),
    val debts: List<PersonDebtWithPayments> = emptyList(),
    /** The transactions that are written down for a day after today. */
    val later: List<Transaction> = emptyList(),
    /** As they are now. */
    val budgets: List<BudgetStatus> = emptyList(),
    /** Currencies in which something was spent that the budgets do not know the worth of. */
    val budgetsWithoutRate: List<String> = emptyList(),
    val periods: Periods
)

/**
 * Works out what is left until pay day, see [LeftUntilPayDay]. What counts, and what does not:
 *
 * - The money in the wallets that count towards the total, without savings goals: what is put aside
 *   is not there to be spent. What is written down for a later day has not happened yet.
 * - Every date of a recurring expense or a bill up to the day before pay day, those that are still
 *   waiting included. What is due on pay day itself is paid from the new money.
 * - Transfers only when they take money out of the wallets that count, into a savings goal for example.
 * - What the user owes somebody and has to pay back before pay day. Without a due date nobody knows when.
 * - What the budgets still have for these days, see [BudgetReserves].
 * - Not what should come in: that counts once it is there.
 *
 * Amounts in other currencies are converted at the saved exchange rates.
 */
class LeftCalculator(private val finances: Finances) {

    private val today = LocalDays.number(finances.now)
    private val wallets = finances.wallets.associateBy { it.id }
    private val categories = finances.categories.associateBy { it.id }
    private val currencies = finances.currencies.associateBy { it.code }
    private val default = finances.currencies.firstOrNull { it.isDefault }

    /** Rules that can be booked. One whose wallet was deleted is paused when it comes due, so nothing comes of it. */
    private val rules = finances.rules.filter { rule -> listOfNotNull(rule.fromWalletId, rule.toWalletId).all { it in wallets } }

    /** The recurring transactions that bring money in, such as a salary or what a business pays its owner. */
    val incomes: List<RecurringTransaction> =
        rules.filter { it.type == TransactionType.INCOME || directionOf(it.type, it.fromWalletId, it.toWalletId) == Direction.IN }

    /** Without any plans up to [lastDay], what is left is simply what there is, and nobody needs to be told. */
    fun hasPlans(lastDay: Long): Boolean = finances.wallets.any { counts(it.id) } &&
        (finances.budgets.isNotEmpty() || planned(Direction.OUT, until = lastDay).isNotEmpty())

    fun until(payDay: NextPayDay): LeftUntilPayDay {
        val lastDay = payDay.day - 1
        val (known, unknown) = moneyToday().partition { (_, amount) -> amount != null }
        val (planned, plannedWithoutRate) = planned(Direction.OUT, until = lastDay).partition { it.inDefault != null }
        return LeftUntilPayDay(
            today = today,
            payDay = payDay,
            currency = default?.code.orEmpty(),
            unit = default?.unit ?: MoneyUnit(symbol = ""),
            wallets = known.mapNotNull { (wallet, amount) ->
                amount?.let { CountedWallet(wallet, it, hasLaterEntries = wallet.id in laterChanges) }
            },
            notCounted = finances.wallets.filter { if (it.isGoal) it.balance.signum() != 0 else !it.isInTotal },
            planned = planned,
            budgets = BudgetReserves(
                budgets = finances.budgets,
                tree = CategoryTree(finances.categories),
                periods = finances.periods,
                now = finances.now,
                lastDay = lastDay,
                decimals = default?.decimals ?: 0,
                plannedUntil = ::plannedSpending,
                later = laterSpending()
            ).all(),
            // While the pay is due it is one of them
            expected = planned(Direction.IN, until = maxOf(lastDay, today)),
            withoutRate = WithoutRate(unknown.map { (wallet, _) -> wallet }, plannedWithoutRate, finances.budgetsWithoutRate)
        )
    }

    // The money that is there

    private val laterChanges: Map<String, BigDecimal> by lazy { finances.later.changesByWallet() }

    private fun moneyToday(): List<Pair<Wallet, BigDecimal?>> = finances.wallets.filter { counts(it.id) }
        .map { it to inDefault(it.balance - (laterChanges[it.id] ?: BigDecimal.ZERO), it.currency) }

    private fun counts(walletId: String?): Boolean = wallets[walletId]?.let { it.isInTotal && !it.isGoal } ?: false

    /** Seen from all the wallets that count: money leaves them, comes into them, or does neither. */
    private enum class Direction { OUT, IN, NONE }

    private fun directionOf(type: TransactionType, from: String?, to: String?): Direction {
        val leaves = type != TransactionType.INCOME && counts(from)
        val arrives = type != TransactionType.EXPENSE && counts(to)
        return when {
            leaves == arrives -> Direction.NONE
            leaves -> Direction.OUT
            else -> Direction.IN
        }
    }

    // What is planned

    private fun planned(direction: Direction, until: Long): List<PlannedMoney> =
        (ofRules(direction, until) + ofEntries(direction, until) + ofDebts(direction, until)).sortedBy { it.days.first() }

    private fun ofRules(direction: Direction, until: Long): List<PlannedMoney> = rules
        .filter { directionOf(it.type, it.fromWalletId, it.toWalletId) == direction }
        .mapNotNull { rule ->
            val days = daysOf(rule, until)
            val wallet = wallets[if (rule.type == TransactionType.INCOME) rule.toWalletId else rule.fromWalletId]
            if (days.isEmpty() || wallet == null) return@mapNotNull null
            money(
                source = PlannedMoney.Source.Rule(rule, categories[rule.categoryId], wallets[rule.toWalletId]),
                days = days,
                each = rule.amount,
                currency = wallet.currency
            )
        }

    private fun daysOf(rule: RecurringTransaction, until: Long): List<Long> =
        rule.openDates(until = LocalDays.start(until), limit = BacklogRule.MAX_DATES).map { LocalDays.number(it.value) }

    private fun ofEntries(direction: Direction, until: Long): List<PlannedMoney> = finances.later
        .filter { LocalDays.number(it.timestamp) <= until && directionOf(it.type, it.fromWalletId, it.toWalletId) == direction }
        .mapNotNull { entry ->
            val wallet = wallets[if (direction == Direction.IN) entry.toWalletId else entry.fromWalletId] ?: return@mapNotNull null
            money(
                source = PlannedMoney.Source.Entry(entry, categories[entry.categoryId], wallets[entry.toWalletId]),
                days = listOf(LocalDays.number(entry.timestamp)),
                each = entry.amount.takeUnless { direction == Direction.IN } ?: entry.destinationAmount ?: entry.amount,
                currency = wallet.currency
            )
        }

    private fun ofDebts(direction: Direction, until: Long): List<PlannedMoney> = finances.debts
        .filter { !it.isSettled && (it.debt.direction == DebtDirection.BORROWED) == (direction == Direction.OUT) }
        .mapNotNull { item ->
            val day = item.debt.dueDate?.let { LocalDays.number(it) }?.takeIf { it <= until } ?: return@mapNotNull null
            money(PlannedMoney.Source.Debt(item.debt), listOf(day), item.remaining, item.debt.currency)
        }

    private fun money(source: PlannedMoney.Source, days: List<Long>, each: BigDecimal, currency: String): PlannedMoney {
        val times = BigDecimal(days.size)
        return PlannedMoney(
            source = source,
            days = days,
            amount = each * times,
            currency = currency,
            unit = currencies[currency]?.unit ?: MoneyUnit.ofCode(currency),
            // Each date by itself, as it will be booked
            inDefault = inDefault(each, currency)?.let { it * times }
        )
    }

    // What budgets count: spending from any wallet, also from one that is not in the money here

    private fun plannedSpending(until: Long): List<Spending> = rules
        .filter { it.type == TransactionType.EXPENSE && it.categoryId !in SystemCategories.notInReports }
        .flatMap { rule ->
            val amount = wallets[rule.fromWalletId]?.let { inDefault(rule.amount, it.currency) } ?: return@flatMap emptyList()
            daysOf(rule, until).map { Spending(it, rule.categoryId, amount) }
        }

    private fun laterSpending(): List<Spending> = finances.later
        .filter { it.type == TransactionType.EXPENSE && it.categoryId !in SystemCategories.notInReports }
        .flatMap { entry ->
            val currency = wallets[entry.fromWalletId]?.currency ?: entry.originalCurrency
            val shares = entry.shares
            shares.converted { inDefault(it, currency) }.orEmpty()
                .mapIndexed { index, amount -> Spending(LocalDays.number(entry.timestamp), shares[index].categoryId, amount) }
        }

    private fun inDefault(amount: BigDecimal, currency: String): BigDecimal? =
        default?.let { currencies[currency]?.convert(amount, it) }
}
