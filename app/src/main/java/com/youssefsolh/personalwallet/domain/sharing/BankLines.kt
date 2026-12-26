package com.youssefsolh.personalwallet.domain.sharing

import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import java.math.BigDecimal

/** What is one line at the bank: usually one transaction. A bill that was paid for friends is several here. */
data class BankLine(
    val transaction: Transaction,
    /** What was lent to the friends with it. */
    val lent: List<Transaction> = emptyList()
) {
    /** What has left the wallet for a bill. For anything else the amount of the transaction. */
    val amount: BigDecimal get() = lent.fold(transaction.amount) { sum, part -> sum + part.amount }

    /** All that is ticked together. */
    val ids: List<String> get() = listOf(transaction.id) + lent.map { it.id }
}

/**
 * These transactions as the bank has them, in the same order. Everything that was lent with a bill goes to the bill, as
 * the [debts] say, if both are among the transactions. A bill that somebody else has paid is unknown to every bank.
 */
fun List<Transaction>.asBankLines(debts: List<PersonDebtWithPayments>): List<BankLine> {
    val bills = filter { it.isBillOfMine }.associateBy { it.id }
    val billOf = debts.mapNotNull { item -> item.debt.transactionId?.let { lent -> bills[item.debt.expenseId]?.let { lent to it.id } } }.toMap()
    val lent = filter { it.id in billOf }.groupBy { billOf.getValue(it.id) }
    return filter { it.id !in billOf && !it.isPaidByOthers }.map { BankLine(it, lent[it.id].orEmpty()) }
}

/** An expense that the user has paid for others as well. */
val Transaction.isBillOfMine: Boolean get() = type == TransactionType.EXPENSE && sharedTotal != null && fromWalletId != null
