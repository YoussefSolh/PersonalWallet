package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class DebtDirection {
    /** The user lent the money: the person owes it to them. */
    LENT,

    /** The user borrowed the money: they owe it to the person. */
    BORROWED
}

/** Money lent to, or borrowed from, another person. */
@Serializable
data class PersonDebt(
    val id: String,
    val person: String,
    val direction: DebtDirection,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** Payments are in this currency too. */
    val currency: String,
    val description: String = "",
    val date: Long,
    val dueDate: Long? = null,
    /** The wallet transaction for handing the money over; null when it did not go through a wallet. */
    val transactionId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** The shared expense it came from, see [Transaction.sharedTotal]. */
    val expenseId: String? = null,
    /** It went with its [expenseId], and comes back with it. A debt that the user deletes by itself is gone for good. */
    val isDeleted: Boolean = false
)

/** A part of a debt that was paid back. */
@Serializable
data class DebtPayment(
    val id: String,
    val debtId: String,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val date: Long,
    val transactionId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Nobody has paid this: it was set off against as much that is owed the other way round. The payment of that debt has the
     * same id here, and one of them is worth nothing without the other. Null also for what was set off before version 0.8.0.
     */
    val setOffId: String? = null
)

data class PersonDebtWithPayments(
    val debt: PersonDebt,
    /** Newest first. */
    val payments: List<DebtPayment> = emptyList()
) {
    val paid: BigDecimal get() = payments.fold(BigDecimal.ZERO) { sum, payment -> sum + payment.amount }
    val remaining: BigDecimal get() = debt.amount - paid
    val isSettled: Boolean get() = remaining.signum() <= 0

    fun isOverdue(now: Long): Boolean = !isSettled && debt.dueDate != null && debt.dueDate < now
}
