package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/** A transaction in a list, with everything its row shows. */
data class ListedTransaction(
    val item: TransactionWithCategory,
    /** The wallets on both sides. Null when there is none on that side, or when it was deleted. */
    val fromWalletName: String? = null,
    val toWalletName: String? = null,
    /** The name is that of a savings goal, which begins with its emoji. */
    val isFromGoal: Boolean = false,
    val isToGoal: Boolean = false,
    /** How the amount that arrived is written, for a transfer that arrived in another currency. */
    val arrivedUnit: MoneyUnit? = null,
    /** False for a transfer in a list of all wallets: the money only moved, so it is neither in nor out. */
    val isInOrOut: Boolean = true,
    val hasPhoto: Boolean = false,
    /** In a list of some categories: what counts of a transaction that is only partly in them, in the currency of its wallet. */
    val countedAmount: BigDecimal? = null,
    /** For an expense that is shared with friends. */
    val sharing: ListedSharing? = null,
    /** The record that has booked it, and the only one that may change it. Null for any other transaction. */
    val owner: RecordOwner? = null
) {
    val id: String get() = item.transaction.id

    /** What has left the wallet with this row: the transaction, and what was lent to friends with it. */
    val amount: BigDecimal get() = item.amountInWallet + (sharing?.lentHere ?: BigDecimal.ZERO)
}

/** How many transactions these rows stand for: a shared expense is one row, but what was lent with it are transactions as well. */
fun Sequence<ListedTransaction>.transactionCount(): Int = sumOf { 1 + (it.sharing?.lentRows?.size ?: 0) }

/** A loan or a savings circle whose money went through a wallet. */
sealed interface RecordOwner {
    data class Loan(val id: String) : RecordOwner
    data class Circle(val id: String) : RecordOwner
}

/** What a row says about a shared expense. */
data class ListedSharing(
    /** The debts that came from it. None for an expense that was deleted. */
    val debts: List<PersonDebtWithPayments>,
    /**
     * What was lent with it, as far as it has no rows of its own: in a list of everything a bill is one row, as at the
     * bank. In a list of one category only the user's own part belongs there, and this is zero.
     */
    val lentHere: BigDecimal = BigDecimal.ZERO,
    /** The transactions behind [lentHere], for whoever needs every single one. */
    val lentRows: List<ListedTransaction> = emptyList()
) {
    /** Who has paid instead of the user. */
    val payer: String? get() = debts.firstOrNull { it.debt.direction == DebtDirection.BORROWED }?.debt?.person
}

/** The transactions of one calendar day, the newest first. */
data class TransactionDay(
    /** The first moment of the day. */
    val start: Long,
    val rows: List<ListedTransaction>,
    /**
     * What came in and went out on this day, added up. Null when that can't be told: money was only
     * moved, not all of the day is in the list, or there is no exchange rate for one of the amounts.
     */
    val total: BigDecimal?
)

/** Transactions in days, the latest first. */
data class TransactionList(
    val days: List<TransactionDay>,
    /** What the totals are in: the currency of the wallet, or the default currency for all wallets. */
    val unit: MoneyUnit,
    /** There are older ones than were asked for. */
    val hasMore: Boolean = false
) {
    val rows: List<ListedTransaction> get() = days.flatMap { it.rows }
}

/** The part of a transaction that sums are made of. */
data class TransactionAmount(
    val type: TransactionType,
    val amount: BigDecimal,
    val fromWalletId: String?,
    val toWalletId: String?,
    /** The currency of the wallet the money left, or came into when it is income. */
    val currency: String,
    /** For a transfer: what arrived. */
    val destinationAmount: BigDecimal?,
    val timestamp: Long,
    /** The user has found it at the bank. */
    val isChecked: Boolean,
    val parts: List<TransactionPart> = emptyList()
)

/** What a number of transactions add up to. */
data class TransactionSums(
    val count: Int,
    val moneyIn: BigDecimal,
    val moneyOut: BigDecimal,
    /** Moved from one wallet to another. When it is about one wallet, transfers are in or out instead. */
    val moved: BigDecimal,
    val unit: MoneyUnit,
    /** The currencies that are missing in the sums, because there is no exchange rate for them. */
    val withoutRate: List<String> = emptyList()
)
