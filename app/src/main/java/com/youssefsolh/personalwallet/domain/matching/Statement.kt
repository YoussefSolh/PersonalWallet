package com.youssefsolh.personalwallet.domain.matching

import java.math.BigDecimal

/** One line of what the bank has written. Days are numbers as in LocalDays. */
class BankLine(
    /** Its place in the file. */
    val index: Int,
    val day: Long,
    /** What it changed in the account: below zero when money went out. */
    val change: BigDecimal,
    val text: String = "",
    /** The bank has not booked it yet, and it can still change or disappear. */
    val isPending: Boolean = false
)

/** A transaction of the app, seen from the wallet that is compared. */
class OwnEntry(
    val id: String,
    val day: Long,
    val change: BigDecimal,
    val text: String = "",
    /** The app has worked the amount out with its own rate, and the bank has another one. */
    val isConverted: Boolean = false,
    /** Its amount can't simply be changed to that of the bank, because it has parts or belongs to something else. */
    val isFixed: Boolean = false,
    /** Found at the bank before, by the user or on an earlier statement. Of a transfer nobody knows in which of its wallets. */
    val isTicked: Boolean = false,
    /** For one of another wallet: income or an expense that could just as well be half of a transfer. */
    val canBeHalf: Boolean = false,
    /** The rule that has booked it with the amount that was planned, which is not always what the bank took. */
    val bookedBy: BookedBy? = null
)

/** A rule by its id, and what its category is called. */
class BookedBy(val ruleId: String, val categoryNames: List<String>)

/** A payment that is planned in this wallet and was not dealt with yet. */
class OpenPayment(
    val target: LineTarget.Planned,
    val day: Long,
    val change: BigDecimal,
    /** As the user has named it, which can be nothing. */
    val name: String,
    val categoryId: String? = null,
    val categoryNames: List<String> = emptyList(),
    /** More than this can't be paid, because no more is owed. */
    val most: BigDecimal? = null
) {
    /** All dates of one rule, and all rounds of one circle, have the same. */
    val source: String
        get() = when (target) {
            is LineTarget.RuleDate -> target.ruleId
            is LineTarget.CircleRound -> "${target.circleId} ${target.isPot}"
        }
}

/** Bills of a credit card that are paid from the wallet that is compared, but not yet as far as the app knows. */
class OpenCardBill(
    val cardId: String,
    val cardName: String,
    /** When it can be paid: from the day after it was made until some days after it is due. */
    val days: LongRange,
    /** What one would pay: this bill, or all that is due. */
    val amounts: List<BigDecimal>,
    val dueDay: Long?
)

/**
 * Transactions that the app keeps apart and the bank has as one line, a loan payment with its interest for example. With
 * [mayBeApart] the bank can also have a line for each, as with the fee of a transfer.
 */
class EntryGroup(val ids: List<String>, val mayBeApart: Boolean = false)

/** What one line of the bank stands for here: a transaction, or several that belong together. */
class OwnUnit(val entries: List<OwnEntry>) {
    val day: Long = entries.first().day
    val change: BigDecimal = entries.fold(BigDecimal.ZERO) { sum, entry -> sum + entry.change }
    val ids: List<String> = entries.map { it.id }
    val isTicked: Boolean = entries.all { it.isTicked }
    val isConverted: Boolean = entries.size == 1 && entries.single().isConverted
}

/** What a statement says about a wallet. */
class StatementMatch(
    val found: List<FoundLine>,
    val missing: List<MissingLine>,
    val onlyHere: List<OnlyHere>,
    /** More than one answer is possible, so the user is asked. */
    val unclear: List<UnclearGroup>,
    /** From before the wallet began. The balance it began with has them already. */
    val beforeStart: List<BankLine>,
    /** For every line that is missing or unclear, by its place: why it may be here, or come here, all the same. */
    val doubts: Map<Int, Doubt> = emptyMap(),
    private val startDay: Long? = null
) {
    fun isBeforeStart(line: BankLine): Boolean = startDay != null && line.day < startDay
}

data class FoundLine(val line: BankLine, val unit: OwnUnit)

/** On the statement, and not here. With a [doubt] the user has to look before it is added. */
class MissingLine(val line: BankLine, val doubt: Doubt? = null)

/** Why a line that was not found may be here all the same. */
sealed interface Doubt {
    /**
     * It is planned, and the app would add it by itself or ask for it. The amount can be another one when the texts agree. Not
     * [isLikely] when something speaks against it: then the user has to say so, and only marking the line means nothing.
     */
    data class Planned(
        val payment: OpenPayment,
        val isLikely: Boolean = true,
        /** Other payments that it could be as well. */
        val others: List<OpenPayment> = emptyList()
    ) : Doubt

    /** A bill of a credit card that is due around that day. */
    data class CardBill(val bill: OpenCardBill) : Doubt

    /** What the line becomes when the user agrees. Null when there is nothing to agree to. */
    val answer: LineTarget?
        get() = when (this) {
            is Planned -> payment.target
            is CardBill -> LineTarget.Transfer(bill.cardId)
            is OtherHalf -> LineTarget.OtherHalf(entryId)
            else -> null
        }

    /** Another wallet has the amount in the other direction: probably the other half of a transfer. */
    data class OtherHalf(val entryId: String) : Doubt

    /** Another wallet has just this amount around that day. */
    data class OtherWallet(val entryId: String) : Doubt

    /** This wallet has the amount as well, and no line for it. That was not asked before because the line could be something nearer. */
    data class SameHere(val entryId: String) : Doubt

    /** This wallet has the amount, but in the other direction. */
    data class OtherDirection(val entryId: String) : Doubt

    /** Nearly the same amount, which may be the same at another exchange rate. */
    data class Similar(val entryId: String) : Doubt

    /** From the day the wallet began, so it may be in the balance it began with. */
    data object FirstDay : Doubt

    /** From the time that was checked with an earlier statement. */
    data object CheckedBefore : Doubt
    data object Pending : Doubt
}

/** Here, and not on the statement. */
class OnlyHere(
    val unit: OwnUnit,
    /** So close to the first or the last day of the statement that the bank may have it on another one. */
    val isAtEdge: Boolean
)

/** Lines and transactions that can belong together in more than one way, or that may not belong together at all. */
class UnclearGroup(val reason: Reason, val lines: List<BankLine>, val units: List<OwnUnit>) {

    enum class Reason {
        /** Several of the same amount within a few days. */
        SAME_AMOUNT,

        /** The same amount, but many days apart. */
        FAR_APART,

        /** Nearly the same amount: probably the exchange rate of the bank. */
        OTHER_RATE,

        /** The app has booked the payment with the amount that was planned, and the bank has another one. */
        OTHER_AMOUNT,

        /** The transaction was found before, and maybe with a line of another statement. */
        FOUND_BEFORE
    }

    /** The transaction takes over the amount of the line. */
    val corrects: Boolean get() = reason == Reason.OTHER_RATE || reason == Reason.OTHER_AMOUNT

    /** One line and one transaction, so there is only yes or no. */
    val isPair: Boolean get() = lines.size == 1 && units.size == 1

    /** Two transactions of one day with the same text, more than the bank has: maybe one was entered twice. */
    val seemsTwice: Boolean
        get() = units.size > lines.size && units.groupBy { unit -> unit.day to unit.entries.map { it.text.trim().lowercase() } }.any { it.value.size > 1 }

    /** The same as long as it is about the same lines and transactions. */
    val key: String get() = "${lines.joinToString(",") { it.index.toString() }}|${units.joinToString(",") { it.ids.joinToString("+") }}"
}
