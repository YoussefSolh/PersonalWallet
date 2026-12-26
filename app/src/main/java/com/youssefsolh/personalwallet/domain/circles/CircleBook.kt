package com.youssefsolh.personalwallet.domain.circles

import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CircleWithDetails
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import java.math.BigDecimal
import java.math.RoundingMode

/** What the user will pay in, or get, on one day. */
data class CirclePlan(val round: Int, val day: Long, val direction: CirclePaymentDirection, val amount: BigDecimal)

/** Where a share can move to. [others] take its place in return; without them the place was free. */
data class SwapTarget(val place: Int, val others: List<CircleMember>)

/** What a payment is for that was made after the group had stopped. */
data class OpenPart(val member: CircleMember, val round: Int, val direction: CirclePaymentDirection, val amount: BigDecimal)

/** A circle with everything that was written down about it, and what follows from that. */
data class CircleBook(
    val circle: SavingsCircle,
    val members: List<CircleMember> = emptyList(),
    val payments: List<CirclePayment> = emptyList()
) {
    val mine: List<CircleMember> get() = members.filter { it.isMe }

    // The rounds

    fun dayOf(round: Int): Long = circle.dayOf(round)

    val lastDay: Long get() = dayOf(circle.rounds)

    /** The last round whose day has come. 0 before the first one. */
    fun roundOn(today: Long): Int = (1..circle.rounds).lastOrNull { dayOf(it) <= today } ?: 0

    fun membersAt(place: Int): List<CircleMember> = members.filter { it.place == place }

    // The amounts

    /** What a share pays in each round. */
    fun shareOf(member: CircleMember): BigDecimal = if (member.isHalf) halfOf(circle.contribution) else circle.contribution

    /** What a share gets when it has its turn: all it pays in over the whole time. */
    fun potOf(member: CircleMember): BigDecimal = shareOf(member) * circle.rounds.toBigDecimal()

    /** What is still to be paid in by this share for a round. */
    fun missing(member: CircleMember, round: Int): BigDecimal =
        (shareOf(member) - sum { it.memberId == member.id && it.round == round && it.direction == CirclePaymentDirection.PAID_IN }).max(BigDecimal.ZERO)

    /** What this share has still to get. */
    fun potLeft(member: CircleMember): BigDecimal =
        (potOf(member) - sum { it.memberId == member.id && it.direction == CirclePaymentDirection.GOT_POT }).max(BigDecimal.ZERO)

    /** Who has not paid all of a round yet. */
    fun unpaid(round: Int): List<CircleMember> = members.filter { missing(it, round).signum() > 0 }

    /** The rounds up to today for which this share has still to pay. */
    fun openRounds(member: CircleMember, today: Long): List<Int> =
        if (isClosed) emptyList() else (1..roundOn(today)).filter { missing(member, it).signum() > 0 }

    /** Something of the pot of this round was handed over already, so its turn can't change any more. */
    fun isHandedOver(round: Int): Boolean =
        payments.any { payment ->
            payment.direction == CirclePaymentDirection.GOT_POT && members.any { it.id == payment.memberId && it.place == round }
        }

    /** So many rounds there must be, or somebody would have got more than they pay in altogether. */
    val fewestRounds: Int
        get() = members.maxOfOrNull { member ->
            sum { it.memberId == member.id && it.direction == CirclePaymentDirection.GOT_POT }
                .divide(shareOf(member), 0, RoundingMode.CEILING).toInt()
        } ?: 0

    // The user's own money

    /** Paid in less got. */
    private val difference: BigDecimal get() = CircleWithDetails(circle, members, payments).ownBalance

    /**
     * What the circle is worth to the user: above zero is money that comes back, below zero is money that is still to be
     * paid in. Together with the wallets it stays the same whatever is paid in or handed over. A group that stops early
     * changes nothing about it: what is open stays open until it is paid, or until the user says that nothing more will come.
     */
    val worth: BigDecimal get() = if (circle.settledDay != null) BigDecimal.ZERO else difference

    /** What the user has said will never come, or never be paid. Zero as long as nothing was said. */
    val givenUp: BigDecimal get() = if (circle.settledDay != null) difference else BigDecimal.ZERO

    /**
     * Divides [amount], paid after the group has stopped, among what is still missing of the user's shares: the rounds in
     * their order, or for money that came back the pots. So it is counted for them when the group goes on after all.
     */
    fun divideOpen(amount: BigDecimal): List<OpenPart> {
        val direction = if (worth.signum() > 0) CirclePaymentDirection.GOT_POT else CirclePaymentDirection.PAID_IN
        val now = roundOn(circle.closedDay ?: lastDay).coerceAtLeast(1)
        val open = if (direction == CirclePaymentDirection.GOT_POT) {
            mine.sortedBy { it.place ?: Int.MAX_VALUE }.map { OpenPart(it, it.place ?: now, direction, potLeft(it)) }
        } else {
            (1..circle.rounds).flatMap { round -> mine.map { OpenPart(it, round, direction, missing(it, round)) } }
        }
        if (amount.signum() > 0) return listOf(OpenPart(mine.first(), now, direction, amount))
        var left = amount
        val parts = open.mapNotNull { part ->
            val of = part.amount.min(left)
            left -= of
            part.copy(amount = of).takeIf { of.signum() > 0 }
        }
        // Only in data that was put together elsewhere more can be open than is missing. Nothing of it may be lost
        return if (left.signum() > 0) parts + OpenPart(mine.first(), now, direction, left) else parts
    }

    /** What the user will pay in and get up to the day [until], what is late included, the earliest first. */
    fun planned(until: Long): List<CirclePlan> {
        // After a group has stopped nobody knows when the rest comes
        if (isClosed) return emptyList()
        return (1..circle.rounds).map { it to dayOf(it) }.takeWhile { (_, day) -> day <= until }.flatMap { (round, day) ->
            listOf(
                CirclePlan(round, day, CirclePaymentDirection.PAID_IN, mine.map { missing(it, round) }.total()),
                CirclePlan(round, day, CirclePaymentDirection.GOT_POT, mine.filter { it.place == round }.map(::potLeft).total())
            )
        }.filter { it.amount.signum() > 0 }
    }

    // How it stands

    /** The group has stopped early. */
    val isClosed: Boolean get() = circle.closedDay != null

    /** Nothing is left to be written down by the one whose list this is, and nothing stands between the user and the group. */
    val isOver: Boolean
        get() {
            if (isClosed) return worth.signum() == 0
            val counted = if (circle.isOrganiser) members else mine
            return counted.isNotEmpty() && counted.all { member ->
                potLeft(member).signum() == 0 && (1..circle.rounds).all { missing(member, it).signum() == 0 }
            }
        }

    // Changing turns

    /**
     * Where this share can move to. A whole one changes with all who have the other turn, half a share with another half.
     * Whoever only keeps their own payments knows nothing of the others, but the turns before today are gone.
     */
    fun swapTargets(member: CircleMember, today: Long): List<SwapTarget> {
        val from = member.place
        if (isClosed || from != null && isHandedOver(from)) return emptyList()
        val first = if (circle.isOrganiser) 1 else roundOn(today).coerceAtLeast(1)
        return (first..circle.rounds).filter { it != from && !isHandedOver(it) }.flatMap { place ->
            val there = membersAt(place)
            val hasRoom = there.halves() + member.halves <= 2
            when {
                // Without a turn of its own there is nothing to give in return
                from == null -> if (hasRoom) listOf(SwapTarget(place, emptyList())) else emptyList()
                !member.isHalf -> listOf(SwapTarget(place, there))
                else -> there.filter { it.isHalf }.map { SwapTarget(place, listOf(it)) } +
                    if (hasRoom) listOf(SwapTarget(place, emptyList())) else emptyList()
            }
        }
    }

    /** The shares that have another turn when [member] moves to [target]. */
    fun swapped(member: CircleMember, target: SwapTarget): List<CircleMember> =
        listOf(member.copy(place = target.place)) + target.others.map { it.copy(place = member.place) }

    /** What is wrong with the plan of a circle, for the form. */
    enum class Problem { NO_NAME, NO_AMOUNT, NOT_TO_BE_HALVED, WRONG_ROUNDS, NO_SHARE, UNNAMED_MEMBER, TOO_MANY_SHARES, PLACE_TAKEN, WRONG_PLACE }

    /** Null when it can be saved. [decimals] are those of its currency. */
    fun problem(decimals: Int): Problem? = when {
        circle.name.isBlank() -> Problem.NO_NAME
        circle.contribution.signum() <= 0 -> Problem.NO_AMOUNT
        circle.rounds !in ROUNDS -> Problem.WRONG_ROUNDS
        if (circle.isOrganiser) members.isEmpty() else mine.isEmpty() -> Problem.NO_SHARE
        members.any { !it.isMe && it.name.isBlank() } -> Problem.UNNAMED_MEMBER
        // Rounded, two halves would not be the whole, and nobody would get what they paid in
        members.any { it.isHalf } && halfOf(circle.contribution).stripTrailingZeros().scale() > decimals -> Problem.NOT_TO_BE_HALVED
        members.halves() > circle.rounds * 2 -> Problem.TOO_MANY_SHARES
        members.any { it.place != null && it.place !in 1..circle.rounds } -> Problem.WRONG_PLACE
        members.filter { it.place != null }.groupBy { it.place }.values.any { it.halves() > 2 } -> Problem.PLACE_TAKEN
        else -> null
    }

    private fun sum(which: (CirclePayment) -> Boolean): BigDecimal = payments.filter(which).map { it.amount }.total()

    companion object {
        /** Two is the smallest group, and nobody waits for more than a hundred rounds. */
        val ROUNDS = 2..100

        private val TWO = BigDecimal(2)

        // Dividing by two always comes out even in decimal numbers
        private fun halfOf(amount: BigDecimal): BigDecimal = amount.divide(TWO)

        private val CircleMember.halves: Int get() = if (isHalf) 1 else 2

        /** How many half shares these are. */
        private fun List<CircleMember>.halves(): Int = sumOf { it.halves }

        internal fun List<BigDecimal>.total(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)
    }
}

/** What follows from what is stored of a circle. */
fun CircleWithDetails.book() = CircleBook(circle, members, payments)
