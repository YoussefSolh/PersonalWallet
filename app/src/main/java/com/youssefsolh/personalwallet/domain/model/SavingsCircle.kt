package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.Recurrence
import java.math.BigDecimal
import kotlinx.serialization.Serializable

/**
 * A group that pays the same amount in every round, and one place gets all of it each time.
 *
 * Money the user pays in comes back to them, so it is neither spent nor earned: its transactions are in
 * [SystemCategories.circleIds], which reports and budgets leave out.
 */
@Serializable
data class SavingsCircle(
    val id: String,
    val name: String,
    val currency: String,
    /** What one whole share pays in each round. */
    val contribution: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val frequency: RecurrenceFrequency,
    /** The day of the first round, a number as in LocalDays. */
    val startDay: Long,
    /** How many rounds there are, and so how many places. */
    val rounds: Int,
    /** True when the user keeps the list for all: then the payments of the others are written down too. */
    val isOrganiser: Boolean = false,
    /** Where the user's own money comes from, unless they choose another wallet. */
    val walletId: String? = null,
    val note: String = "",
    /** The day on which the group stopped before its last round. What is open stays open. */
    val closedDay: Long? = null,
    /** The day on which the user said that nothing more will come. Only then is it worth nothing any more. */
    val settledDay: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
) {
    /** The day of a [round]. The first one is 1, as the first place is. */
    fun dayOf(round: Int): Long = Recurrence.day(startDay, frequency, round - 1)
}

/**
 * One share of a circle. Somebody with two places has two of them, under the same name, and two
 * halves have the same place.
 */
@Serializable
data class CircleMember(
    val id: String,
    val circleId: String,
    val name: String,
    /** The user's own share. */
    val isMe: Boolean = false,
    /** The round in which this share gets the pot, from 1 on. Null as long as nobody knows: the order is often drawn later. */
    val place: Int? = null,
    val isHalf: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

enum class CirclePaymentDirection { PAID_IN, GOT_POT }

enum class CirclePaymentMethod { CASH, TRANSFER }

/** What a share has paid in a round, or the pot that it got. */
@Serializable
data class CirclePayment(
    val id: String,
    val circleId: String,
    val memberId: String,
    /** From 1 on. */
    val round: Int,
    val direction: CirclePaymentDirection,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** A number as in LocalDays. */
    val day: Long,
    /**
     * Only for the user's own money, when it went through a wallet. Several shares can be paid with one transaction, and
     * then all of their payments name it.
     */
    val transactionId: String? = null,
    val method: CirclePaymentMethod? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class CircleWithDetails(
    val circle: SavingsCircle,
    /** By their place. Those without one come last. */
    val members: List<CircleMember> = emptyList(),
    /** The oldest first. */
    val payments: List<CirclePayment> = emptyList()
) {
    val ownShares: List<CircleMember> get() = members.filter { it.isMe }

    /**
     * What the user has paid in and not got back yet. Below zero after getting the pot early: that much they still have to pay in.
     */
    val ownBalance: BigDecimal
        get() {
            val own = ownShares.mapTo(HashSet()) { it.id }
            return payments.filter { it.memberId in own }.fold(BigDecimal.ZERO) { sum, payment ->
                if (payment.direction == CirclePaymentDirection.PAID_IN) sum + payment.amount else sum - payment.amount
            }
        }
}
