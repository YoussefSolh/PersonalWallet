package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.isGoal
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.math.BigDecimal
import java.util.UUID

/** What one date of a plan costs, and how much of it is spent. */
data class PlannedPayment(val amount: BigDecimal, val spent: BigDecimal)

enum class RecurrenceFrequency { DAILY, WEEKLY, EVERY_TWO_WEEKS, MONTHLY, YEARLY }

/**
 * A transaction the app adds by itself on a schedule: rent, a salary, a subscription. Or a bill,
 * when it [asksFirst]: then the app only says that its day has come, and the user adds it or skips it.
 *
 * Its dates are counted from [startDate], not from the one before, so a rule that starts
 * on the 31st goes back to the 31st after a shorter month.
 */
@Serializable
data class RecurringTransaction(
    val id: String,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val type: TransactionType,
    val description: String,
    val categoryId: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    val frequency: RecurrenceFrequency,
    val startDate: Long,
    /** How many dates of the rule have been dealt with, so also the number of the next one. */
    val nextIndex: Int = 0,
    val isPaused: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /**
     * The last day on which it may be due, whatever its time of day, or null when it goes on for
     * good. For a rule that runs a number of times it is the very moment of the last one.
     */
    val endDate: Long? = null,
    /** True for a bill the user wants to confirm: it is not added by itself, the app asks when it is due. */
    val asksFirst: Boolean = false,
    /** For a purchase that is paid in instalments: what it costs altogether. The last one takes what rounding has left over. */
    val instalmentTotal: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /**
     * The [DebitCard] it is paid with. It stays here when the card is deleted or switched off, so that it counts again when
     * the card comes back. Until then the transactions are added without it.
     */
    val debitCardId: String? = null,
    /** Only the user says so. The app may suggest it. */
    val isSubscription: Boolean = false,
    /** The last day that costs nothing. This and the next day are numbers as in LocalDays. */
    val trialEndsOn: Long? = null,
    /** What it cost before [amount], and since when it costs [amount]. Both are null while the price has never changed. */
    val previousAmount: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    val amountChangedOn: Long? = null,
    /**
     * For the payments of a loan, while something looks ahead: what each date from the next one on costs. It is worked out
     * from the loan and not stored. Everywhere else [amount] is what the next one costs.
     */
    @Transient
    val plan: List<PlannedPayment>? = null
) {
    /** When the next transaction is due. */
    val nextDate: Long get() = dateOf(nextIndex)

    /** True once its last date has been dealt with: nothing comes any more. */
    val hasEnded: Boolean get() = !isWithinEnd(nextIndex, nextDate)

    /** What the date with this number costs. Always the usual amount, except for the last one of a purchase in instalments. */
    fun amountOf(index: Int): BigDecimal =
        plan?.getOrNull(index - nextIndex)?.amount ?: if (instalmentTotal == null || index + 1 != times) amount else instalmentTotal - amount * index.toBigDecimal()

    /** How much of that is spent, for budgets: of the payment of a loan only the interest. */
    fun spentOf(index: Int): BigDecimal = plan?.getOrNull(index - nextIndex)?.spent ?: amountOf(index)

    /** What the next date costs. */
    val nextAmount: BigDecimal get() = amountOf(nextIndex)

    /** How many dates it has in all. Null when it goes on for good. */
    val times: Int?
        get() = endDate?.let {
            // Its end is the moment of the last one. In another time zone the two can be on different days, around the end
            // of a month by up to three, and still nothing of the price may be left out or paid twice
            Recurrence.count(startDate, frequency, if (isMonthlyPurchase) it + HALF_A_MONTH else it)
        }

    private val isMonthlyPurchase: Boolean get() = instalmentTotal != null && frequency == RecurrenceFrequency.MONTHLY

    /** Whether the user has said how many times it runs, and not until which day. */
    val runsNumberOfTimes: Boolean get() = times.let { it != null && it > 0 && (isMonthlyPurchase || dateOf(it - 1) == endDate) }

    /** What the dates to come add up to with the usual amount. Null when it goes on for good. */
    val amountToCome: BigDecimal?
        get() = times?.let { times ->
            val left = (times - nextIndex).coerceAtLeast(0)
            if (left == 0) amount * BigDecimal.ZERO else amount * (left - 1).toBigDecimal() + amountOf(times - 1)
        }

    /** Whether [instalmentTotal] can be what all dates add up to, with something left for the last one. */
    val hasSoundInstalments: Boolean
        get() {
            val total = instalmentTotal ?: return true
            val times = times ?: return false
            return type == TransactionType.EXPENSE && times > 0 && amount.signum() > 0 && total > amount * (times - 1).toBigDecimal()
        }

    fun dateOf(index: Int): Long = Recurrence.date(startDate, frequency, index)

    /**
     * Whether its next date has come. That is so from the start of the day on, whatever time of
     * day the date has, so that the rent is there in the morning.
     */
    fun isDue(now: Long): Boolean = !isPaused && !hasEnded && LocalDays.number(nextDate) <= LocalDays.number(now)

    /** Whether it takes more out of the savings goal [from] than there is in it. A goal can't be overdrawn. */
    fun lacksMoneyIn(from: Wallet?): Boolean = from != null && from.isGoal && amount > from.balance

    /**
     * Whether its date has come and needs an answer. That is so for every bill. Anything else is added by
     * the app, unless there is too little in the savings goal [from] that it takes the money out of, or
     * the daily [work] was done so long ago that the clock may be wrong.
     */
    fun isWaiting(now: Long, from: Wallet?, work: DailyWorkTimes): Boolean =
        isDue(now) && (asksFirst || work.isLongAgo(now) || lacksMoneyIn(from))

    /**
     * The dates from the next one up to the day of [until], with their numbers, oldest first. At
     * most [limit] of them: a daily rule may have been forgotten for years.
     */
    fun openDates(until: Long, limit: Int = 100): List<IndexedValue<Long>> {
        if (isPaused) return emptyList()
        val lastDay = LocalDays.number(until)
        return generateSequence(nextIndex) { it + 1 }
            .map { IndexedValue(it, dateOf(it)) }
            .takeWhile { (index, date) -> LocalDays.number(date) <= lastDay && isWithinEnd(index, date) }
            .take(limit)
            .toList()
    }

    private fun isWithinEnd(index: Int, date: Long): Boolean = when {
        endDate == null -> true
        isMonthlyPurchase -> index < (times ?: 0)
        else -> LocalDays.number(date) <= LocalDays.number(endDate)
    }

    private companion object {
        const val HALF_A_MONTH = 14 * LocalDays.DAY_MILLIS
    }
}

/**
 * The transaction for the next date of the rule. A bill may turn out to be more or less than
 * usual, and may have been paid on another day.
 */
fun RecurringTransaction.toTransaction(now: Long, amount: BigDecimal = nextAmount, date: Long = nextDate) = Transaction(
    id = UUID.randomUUID().toString(),
    amount = amount,
    type = type,
    description = description,
    categoryId = categoryId,
    fromWalletId = fromWalletId,
    toWalletId = toWalletId,
    timestamp = date,
    createdAt = now,
    updatedAt = now,
    debitCardId = debitCardId
)
