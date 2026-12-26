package com.youssefsolh.personalwallet.domain.circles

import com.youssefsolh.personalwallet.domain.model.BigDecimalSerializer
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import kotlinx.serialization.Serializable
import java.math.BigDecimal

/** Which way money went: into the pot, or all of it to the one whose turn it was. */
enum class CircleDirection { PAID_IN, GOT_POT }

/** How somebody has paid. It is for the list of the one who keeps it. */
enum class PaymentMethod { CASH, TRANSFER }

/**
 * A group that saves together. In every round each share pays in the same [contribution], and one of them gets all of it,
 * until every one had its turn.
 */
@Serializable
data class SavingsCircle(
    val id: String,
    val name: String,
    val currency: String,
    /** What one whole share pays in each round. */
    val contribution: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val frequency: RecurrenceFrequency,
    /** The number of the day of the first round, see [com.youssefsolh.personalwallet.domain.util.LocalDays]. */
    val startDay: Long,
    /** How many turns there are, and so how many whole shares. */
    val rounds: Int,
    /** The user keeps the list for all, and not only their own payments. */
    val isOrganiser: Boolean = false,
    /** The wallet that is offered first. */
    val walletId: String? = null,
    val note: String = "",
    /** The day on which the group stopped before every one had a turn. What is open then stays open. */
    val closedDay: Long? = null,
    /** The day on which the user has said that nothing more will come of what was open. */
    val settledDay: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** One share. Somebody with two shares is there twice, and two halves have one turn together. */
@Serializable
data class CircleMember(
    val id: String,
    val circleId: String,
    val name: String,
    val isMe: Boolean = false,
    /** The number of the round in which the share gets the pot, from 1 on. Null while the order is not decided. */
    val place: Int? = null,
    val isHalf: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

/** What one share has paid in for a round, or got. */
@Serializable
data class CirclePayment(
    val id: String,
    val circleId: String,
    val memberId: String,
    val round: Int,
    val direction: CircleDirection,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val day: Long,
    /** The user's own money went through a wallet. What others pay never does. */
    val transactionId: String? = null,
    val method: PaymentMethod? = null,
    val createdAt: Long = System.currentTimeMillis()
)
