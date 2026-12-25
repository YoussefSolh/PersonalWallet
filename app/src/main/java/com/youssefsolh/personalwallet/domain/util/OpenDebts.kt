package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PAYMENT_ORDER
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import java.math.BigDecimal

/** What is open in one currency, in both directions. */
data class OpenBalance(
    val currency: String,
    val owedToUser: BigDecimal,
    val owedByUser: BigDecimal
) {
    /** Above zero when more is owed to the user, below it when the user owes more. */
    val difference: BigDecimal get() = owedToUser - owedByUser
    val isBothWays: Boolean get() = owedToUser.signum() > 0 && owedByUser.signum() > 0

    fun of(direction: DebtDirection): BigDecimal = if (direction == DebtDirection.LENT) owedToUser else owedByUser
}

/** What is open in each currency. The one in which something is due first comes first. */
fun List<PersonDebtWithPayments>.openBalances(): List<OpenBalance> =
    filterNot { it.isSettled }.sortedWith(PAYMENT_ORDER).groupBy { it.debt.currency }
        .map { (currency, debts) ->
            OpenBalance(currency, debts.openIn(DebtDirection.LENT), debts.openIn(DebtDirection.BORROWED))
        }

private fun List<PersonDebtWithPayments>.openIn(direction: DebtDirection): BigDecimal =
    filter { it.debt.direction == direction }.fold(BigDecimal.ZERO) { sum, item -> sum + item.remaining }

/**
 * What is open, added up in one currency. Other currencies are converted at the saved rates. Those
 * without a rate are left out, and whoever shows the total says so, as with [TotalBalance].
 */
data class DebtTotal(
    val owedToUser: BigDecimal = BigDecimal.ZERO,
    val owedByUser: BigDecimal = BigDecimal.ZERO,
    /** How the amounts are written. */
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    /** The code of the currency the amounts are in, when some of them were converted to it. */
    val convertedTo: String? = null,
    /** The codes of the currencies that are left out. */
    val withoutRate: List<String> = emptyList()
) {
    /** Above zero when more is owed to the user, below it when the user owes more. */
    val difference: BigDecimal get() = owedToUser - owedByUser
    val isBothWays: Boolean get() = owedToUser.signum() > 0 && owedByUser.signum() > 0

    /** Something is open, but nobody can say how much, because none of it has an exchange rate. */
    val isUnknown: Boolean get() = withoutRate.isNotEmpty() && owedToUser.signum() == 0 && owedByUser.signum() == 0

    companion object {
        /** In the default currency. */
        fun inDefaultCurrency(debts: List<PersonDebtWithPayments>, currencies: List<Currency>): DebtTotal {
            val byCode = currencies.associateBy { it.code }
            val default = currencies.firstOrNull { it.isDefault }
            val balances = debts.openBalances()
            val (counted, leftOut) = balances.partition { default != null && byCode[it.currency]?.canBeIn(default) == true }

            fun sum(amount: (OpenBalance) -> BigDecimal): BigDecimal = counted
                .mapNotNull { balance -> default?.let { byCode[balance.currency]?.convert(amount(balance), it) } }
                .fold(BigDecimal.ZERO, BigDecimal::add)

            return DebtTotal(
                owedToUser = sum { it.owedToUser },
                owedByUser = sum { it.owedByUser },
                unit = default?.unit ?: MoneyUnit(symbol = ""),
                convertedTo = default?.code?.takeIf { code -> counted.any { it.currency != code } },
                withoutRate = leftOut.map { it.currency }.sorted()
            )
        }

        /**
         * In the currency of the debts when all of them are in the same one: then the sum is exact and
         * needs no rate. Otherwise in the default currency.
         */
        fun of(debts: List<PersonDebtWithPayments>, currencies: List<Currency>): DebtTotal {
            val only = debts.openBalances().singleOrNull() ?: return inDefaultCurrency(debts, currencies)
            return DebtTotal(
                owedToUser = only.owedToUser,
                owedByUser = only.owedByUser,
                unit = currencies.firstOrNull { it.code == only.currency }?.unit ?: MoneyUnit.ofCode(only.currency)
            )
        }

        private fun Currency.canBeIn(target: Currency): Boolean = convert(BigDecimal.ZERO, target) != null
    }
}
