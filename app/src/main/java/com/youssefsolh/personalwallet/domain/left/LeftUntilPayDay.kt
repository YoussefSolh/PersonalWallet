package com.youssefsolh.personalwallet.domain.left

import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import com.youssefsolh.personalwallet.domain.util.CardBill
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * What can still be spent until pay day: the money that is in the wallets, less every payment that is
 * planned before that day, less what the budgets still have for the days until then.
 *
 * Everything the number is made of is in here, so that a page can explain it line by line. The
 * amounts are in the default currency, and days are numbers, see LocalDays.
 */
data class LeftUntilPayDay(
    val today: Long,
    val payDay: NextPayDay,
    /** The code of the default currency, and how its amounts are written. */
    val currency: String,
    val unit: MoneyUnit,
    /** The wallets that count: not savings goals or credit cards, and none that the user leaves out of the total. */
    val wallets: List<CountedWallet>,
    /** Goals with money in them and wallets that the user leaves out. */
    val notCounted: List<Wallet> = emptyList(),
    /** What goes out before pay day, the first one first. */
    val planned: List<PlannedMoney> = emptyList(),
    val budgets: List<BudgetReserve> = emptyList(),
    /**
     * What should come in before pay day, and the pay itself while it is due. It does not count until
     * it is there: a payment comes for sure, money may come later or not at all, and then too much
     * would have been spent.
     */
    val expected: List<PlannedMoney> = emptyList(),
    /** What is missing because its currency has no exchange rate. */
    val withoutRate: WithoutRate = WithoutRate(),
    /** Credit cards on which something is owed that has to be paid only after pay day. */
    val dueLater: List<Wallet> = emptyList()
) {
    val money: BigDecimal = wallets.sumOf { it.amount }
    val plannedSum: BigDecimal = planned.sumOf { it.inDefault ?: BigDecimal.ZERO }
    val reserved: BigDecimal = budgets.sumOf { it.amount }

    /** Below zero when that much is missing. */
    val amount: BigDecimal = money - plannedSum - reserved

    /** The last day the money has to be enough for. */
    val lastDay: Long get() = payDay.day - 1

    /** How many days that are, today included. None while the pay is due and not there yet. */
    val days: Int get() = (payDay.day - today).coerceAtLeast(0).toInt()

    val isPayDue: Boolean get() = days == 0

    /** Whether some of it had to be converted at the saved rates. */
    val isConverted: Boolean get() = wallets.any { it.wallet.currency != currency } || planned.any { it.currency != currency }

    /**
     * What that is for each day, rounded down to something that is easy to remember: whole units from
     * ten on, and three digits followed by zeros in large amounts. Its scale says how many decimals to
     * show. Null when nothing is left.
     */
    val perDay: BigDecimal?
        get() {
            if (days == 0 || amount.signum() <= 0) return null
            val exact = amount.divide(BigDecimal(days), MathContext(20, RoundingMode.DOWN))
            val digitsBeforePoint = exact.precision() - exact.scale()
            val rounded = if (digitsBeforePoint >= 2) {
                exact.round(MathContext(minOf(digitsBeforePoint, 3), RoundingMode.DOWN)).setScale(0)
            } else {
                exact.round(MathContext(2, RoundingMode.DOWN)).setScale(unit.decimals, RoundingMode.DOWN)
            }
            return rounded.takeIf { it.signum() > 0 }
        }
}

/** A wallet with what is in it today. */
data class CountedWallet(
    val wallet: Wallet,
    /** Without what is written down for a later day. The balance of the wallet has that already. */
    val amount: BigDecimal,
    val hasLaterEntries: Boolean = false
)

/** Money that is planned to go out, or to come in, on one day or on several. */
data class PlannedMoney(
    val source: Source,
    /** The first one first. In the past for a bill that is waiting and for a debt that is overdue. */
    val days: List<Long>,
    /** On all of the days together, in the currency it is planned in. */
    val amount: BigDecimal,
    val currency: String,
    val unit: MoneyUnit,
    /** The same in the default currency. Null without an exchange rate: then it is in no sum. */
    val inDefault: BigDecimal?
) {
    sealed interface Source {
        /** A bill or a recurring transaction. The category is null when it no longer exists. */
        data class Rule(val rule: RecurringTransaction, val category: Category?, val toWallet: Wallet?) : Source

        /** A transaction that is written down for a later day. */
        data class Entry(val transaction: Transaction, val category: Category?, val toWallet: Wallet?) : Source

        data class Debt(val debt: PersonDebt) : Source

        /** The bill of a credit card. Null when nobody knows when it is due, and all that is owed counts. */
        data class Card(val card: Wallet, val bill: CardBill?) : Source

        /** From a part of the app that has a plan of its own. */
        data class Item(val item: PlannedItem) : Source
    }
}

/**
 * What a budget still has for the days until pay day. The other numbers say how its [amount] comes
 * about: what is left in the budget, less [planned], for [days] of [daysLeft], and [forLater], less [inside].
 */
data class BudgetReserve(
    val status: BudgetStatus,
    /** Never below zero. */
    val amount: BigDecimal,
    /** Payments that are planned in this budget. They are counted as payments, not a second time here. */
    val planned: BigDecimal = BigDecimal.ZERO,
    /** How many days of its present period are before pay day, and how many are left in it, today included. */
    val days: Int = 0,
    val daysLeft: Int = 0,
    /** For the periods of the budget that begin before pay day. */
    val forLater: BigDecimal = BigDecimal.ZERO,
    /** What the [insideBudgets] have, which is counted there. */
    val inside: BigDecimal = BigDecimal.ZERO,
    /** Budgets that are a part of this one, for its subcategories for example, and have something left. */
    val insideBudgets: List<BudgetStatus> = emptyList()
)

/** Nobody knows what this is worth in the default currency. It is in no number, and whoever shows one says so. */
data class WithoutRate(
    val wallets: List<Wallet> = emptyList(),
    val planned: List<PlannedMoney> = emptyList(),
    /** Currencies in which something was spent that is missing in the budgets. */
    val inBudgets: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = wallets.isEmpty() && planned.isEmpty() && inBudgets.isEmpty()

    /** The codes of all the currencies this is about. */
    val currencies: List<String>
        get() = (wallets.map { it.currency } + planned.map { it.currency } + inBudgets).distinct().sorted()
}
