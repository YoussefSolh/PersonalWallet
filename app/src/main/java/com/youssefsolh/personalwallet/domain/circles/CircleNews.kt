package com.youssefsolh.personalwallet.domain.circles

import com.youssefsolh.personalwallet.domain.circles.CircleBook.Companion.total
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import java.math.BigDecimal

/** Something in a circle that the user should hear of on one day. */
data class CircleNews(
    val kind: Kind,
    val round: Int,
    /** The day of the round. */
    val day: Long,
    /** What the user pays in or gets. For [Kind.LIST] what the others have not paid yet. */
    val amount: BigDecimal,
    /** For [Kind.LIST] how many shares are open. */
    val openShares: Int = 0
) {
    enum class Kind { PAY_IN, GET_POT, LIST }

    /** Tells it from everything else that is said about any circle. */
    fun idIn(circleId: String) = "$circleId/$kind/$round"
}

/**
 * What needs the user [today], and holds until it is dealt with: payments whose day has come, [daysBefore] earlier if they
 * want that, the pot from the day of their turn on, and for an organiser from the next day on who has not paid.
 */
fun CircleBook.newsOn(today: Long, daysBefore: Int = 0): List<CircleNews> {
    val own = planned(until = today + daysBefore).filter { it.direction == CirclePaymentDirection.PAID_IN || it.day <= today }.map {
        val kind = if (it.direction == CirclePaymentDirection.PAID_IN) CircleNews.Kind.PAY_IN else CircleNews.Kind.GET_POT
        CircleNews(kind, it.round, it.day, it.amount)
    }
    return own + listOfNotNull(openList(today))
}

/** The last round that is over by a day and not paid by all. The user's own payments are told of by themselves. */
private fun CircleBook.openList(today: Long): CircleNews? {
    if (!circle.isOrganiser || isClosed) return null
    return (roundOn(today - 1) downTo 1).firstNotNullOfOrNull { round ->
        val open = unpaid(round).filterNot { it.isMe }
        if (open.isEmpty()) {
            null
        } else {
            CircleNews(CircleNews.Kind.LIST, round, dayOf(round), open.map { missing(it, round) }.total(), openShares = open.size)
        }
    }
}

/**
 * What to say in a notification for these [days], of which the last one is today: a payment on its day, [daysBefore] and once
 * more on the day after, the pot on its day, and the list of an organiser on the day after. Rounds are dealt with one after
 * the other, as the dates of a bill are, so of each kind it is about the oldest one that is open.
 */
fun CircleBook.toldOn(days: LongRange, daysBefore: Int): List<CircleNews> {
    fun isTold(news: CircleNews) = when (news.kind) {
        CircleNews.Kind.PAY_IN ->
            news.day in days || news.day + 1 in days || daysBefore > 0 && news.day > days.last && news.day - daysBefore in days
        CircleNews.Kind.GET_POT -> news.day in days
        CircleNews.Kind.LIST -> news.day + 1 in days
    }
    return newsOn(days.last, daysBefore).groupBy { it.kind }.values.filter { it.any(::isTold) }.map { news -> news.minBy { it.round } }
}
