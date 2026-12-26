package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.ForecastMonth
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SpendingEstimate
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import java.math.BigDecimal
import java.math.RoundingMode

/** Everything a forecast is made of, as it is at one moment. */
data class ForecastSources(
    val now: Long,
    val periods: Periods,
    val wallets: List<Wallet>,
    val currencies: List<Currency>,
    val rules: List<RecurringTransaction> = emptyList(),
    val debts: List<PersonDebtWithPayments> = emptyList(),
    /** The transactions that are written down for a day after today. */
    val later: List<Transaction> = emptyList(),
    /** What other parts of the app have planned. */
    val items: List<PlannedItem> = emptyList(),
    /** The expenses that reports count, in the time of [ForecastCalculator.pastMonths]. */
    val spent: List<Transaction> = emptyList(),
    /** Whether anything was entered for a day before that time. */
    val hasEarlier: Boolean = false,
    val isEstimateCounted: Boolean = true
)

/**
 * Works out how much there will be at the end of each month, see [Forecast]. What counts, and what does not:
 *
 * - The wallets that count towards the total, savings goals included. A credit card is one of them: what is owed on it
 *   is a balance below zero, so it is taken off today, and paying its bill moves money without changing the sum.
 * - Every date of a recurring transaction, waiting ones included. A purchase in instalments is one that ends. Its
 *   instalments still to come are not in the balance of the card yet, so they count on their days, and only then.
 * - Transfers only when they lead into or out of the wallets that count.
 * - Debts with a due date. What somebody should have paid back to the user by now is not counted: nobody knows when it comes.
 * - What other parts of the app have planned, see [PlannedItem].
 * - What is written down for a later day, in that month and not yet today.
 * - An estimate of all other spending: the average of the last three full months, without what recurring
 *   transactions have booked, because those count by themselves. It can be turned off.
 */
class ForecastCalculator(private val sources: ForecastSources) {

    private val today = LocalDays.number(sources.now)
    private val wallets = sources.wallets.associateBy { it.id }
    private val currencies = sources.currencies.associateBy { it.code }
    private val default = sources.currencies.firstOrNull { it.isDefault }
    private val withoutRate = sortedSetOf<String>()

    private class Change(val day: Long, val amount: BigDecimal)

    fun forecast(): Forecast {
        val months = generateSequence(sources.periods.month(sources.now)) { sources.periods.month(it.end + 1) }
            .take(MONTHS_AHEAD + 1).toList()
        val changes = ofRules(until = LocalDays.number(months.last().end)) + ofDebts() + ofItems()
        val laterChanges = sources.later.changesByWallet()
        val balance = sources.wallets.filter { counts(it.id) }
            .map { inDefault(it.balance - (laterChanges[it.id] ?: BigDecimal.ZERO), it.currency) }.sum()
        val estimate = estimate()

        var atEnd = balance
        val forecast = months.map { month ->
            val days = LocalDays.number(month.start)..LocalDays.number(month.end)
            val all = changes.filter { it.day in days }.map { it.amount } + ofLater(month)
            val income = all.filter { it.signum() > 0 }.sum()
            val planned = all.filter { it.signum() < 0 }.sum().negate()
            val estimated = estimate?.takeIf { sources.isEstimateCounted }?.let { partOf(it.perMonth, days) } ?: ZERO
            atEnd += income - planned - estimated
            ForecastMonth(month.start, month.end, income, planned, estimated, atEnd)
        }
        return Forecast(
            now = sources.now,
            unit = default?.unit ?: MoneyUnit(symbol = ""),
            balance = balance,
            months = forecast,
            estimate = estimate,
            isEstimateCounted = sources.isEstimateCounted,
            hasIncome = sources.rules.any { !it.isPaused && !it.hasEnded && directionOf(it.type, it.fromWalletId, it.toWalletId) > 0 },
            notCounted = sources.wallets.filter { !it.isInTotal },
            withoutRate = withoutRate.toList(),
            hasWallets = sources.wallets.any { counts(it.id) }
        )
    }

    private fun counts(walletId: String?): Boolean = wallets[walletId]?.isInTotal ?: false

    /** Seen from all the wallets that count: 1 when money comes in, -1 when it leaves them, otherwise 0. */
    private fun directionOf(type: TransactionType, from: String?, to: String?): Int {
        val leaves = type != TransactionType.INCOME && counts(from)
        val arrives = type != TransactionType.EXPENSE && counts(to)
        return (if (arrives) 1 else 0) - (if (leaves) 1 else 0)
    }

    private fun ofRules(until: Long): List<Change> = sources.rules.flatMap { rule ->
        // One whose wallet was deleted is paused when it comes due, so nothing comes of it
        if (listOfNotNull(rule.fromWalletId, rule.toWalletId).any { it !in wallets }) return@flatMap emptyList()
        val direction = directionOf(rule.type, rule.fromWalletId, rule.toWalletId)
        val currency = wallets[if (rule.type == TransactionType.INCOME) rule.toWalletId else rule.fromWalletId]?.currency
        if (direction == 0 || currency == null) return@flatMap emptyList()
        rule.openDates(until = LocalDays.start(until), limit = MOST_DATES).mapNotNull { (index, date) ->
            // Each date by itself, as it will be booked
            inDefault(rule.amountOf(index), currency)?.let { Change(maxOf(LocalDays.number(date), today), it * BigDecimal(direction)) }
        }
    }

    private fun ofDebts(): List<Change> = sources.debts.filter { !it.isSettled }.mapNotNull { item ->
        val due = item.debt.dueDate?.let { LocalDays.number(it) } ?: return@mapNotNull null
        val isMine = item.debt.direction == DebtDirection.BORROWED
        if (!isMine && due < today) return@mapNotNull null
        inDefault(item.remaining, item.debt.currency)?.let { Change(maxOf(due, today), if (isMine) it.negate() else it) }
    }

    /** Without a wallet it goes through one of those that count. */
    private fun ofItems(): List<Change> = sources.items.filter { it.walletId !in wallets || counts(it.walletId) }.mapNotNull { item ->
        inDefault(item.amount, item.currency)?.let { Change(maxOf(item.day, today), if (item.isIncome) it else it.negate()) }
    }

    /** One number for each transaction, except within the wallets that count. There only what the bank's own rate has changed is left. */
    private fun ofLater(month: ReportBuckets.Range): List<BigDecimal> = sources.later
        .filter { it.timestamp in month.start..month.end }
        .map { transaction ->
            listOf(transaction).changesByWallet().filterKeys(::counts)
                .map { (id, change) -> inDefault(change, wallets.getValue(id).currency) }.sum()
        }

    /** What the average leaves of a month when only some of its [days] are still to come. Today is over as far as it is concerned. */
    private fun partOf(perMonth: BigDecimal, days: LongRange): BigDecimal {
        val toCome = days.last - maxOf(days.first - 1, today)
        val all = days.last - days.first + 1
        return perMonth.multiply(BigDecimal(toCome)).divide(BigDecimal(all), decimals, RoundingMode.HALF_UP)
    }

    private fun estimate(): SpendingEstimate? {
        val window = pastMonths(sources.now, sources.periods)
        // The month in which somebody began has only a part of their spending in it
        val firstDay = if (sources.hasEarlier) window.first().start else sources.spent.minOfOrNull { it.timestamp } ?: return null
        val months = window.filter { LocalDays.number(it.start) >= LocalDays.number(firstDay) }
        if (months.isEmpty()) return null
        val sum = sources.spent.withoutThoseOf(sources.rules, since = window.first().start)
            .filter { it.timestamp in months.first().start..months.last().end }
            // What came out of a wallet that is gone now was spent all the same
            .filter { it.fromWalletId !in wallets || counts(it.fromWalletId) }
            .map { inDefault(it.amount, wallets[it.fromWalletId]?.currency ?: it.originalCurrency) }.sum()
        return SpendingEstimate(sum.divide(BigDecimal(months.size), decimals, RoundingMode.HALF_UP), months.first().start, months.last().end)
    }

    private val decimals: Int get() = default?.decimals ?: CurrencyDecimals.DEFAULT

    private fun inDefault(amount: BigDecimal, currency: String): BigDecimal? {
        val converted = default?.let { currencies[currency]?.convert(amount, it) }
        if (converted == null && amount.signum() != 0) withoutRate += currency
        return converted
    }

    private fun List<BigDecimal?>.sum(): BigDecimal = fold(ZERO) { sum, amount -> if (amount == null) sum else sum + amount }

    companion object {
        const val MONTHS_AHEAD = 12
        private const val PAST_MONTHS = 3
        private val ZERO = BigDecimal.ZERO

        /** A daily one for more than a year, after as many that are still waiting as the app adds by itself. */
        private const val MOST_DATES = 1_500

        /** The last full months before [now], the earliest first: what the average is taken of. */
        fun pastMonths(now: Long, periods: Periods): List<ReportBuckets.Range> =
            generateSequence(periods.month(periods.month(now).start - 1)) { periods.month(it.start - 1) }.take(PAST_MONTHS).toList().reversed()
    }
}
