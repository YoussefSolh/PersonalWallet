package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.Recurrence
import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class RecurrenceFrequency { DAILY, WEEKLY, EVERY_TWO_WEEKS, MONTHLY, YEARLY }

/**
 * A transaction the app adds by itself on a schedule: rent, a salary, a subscription.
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
    /** The last day on which it may be due, or null when it goes on for good. */
    val endDate: Long? = null,
    /** True for a bill the user wants to confirm: it is not added by itself, the app asks when it is due. */
    val asksFirst: Boolean = false
) {
    /** When the next transaction is due. */
    val nextDate: Long get() = Recurrence.date(startDate, frequency, nextIndex)
}
