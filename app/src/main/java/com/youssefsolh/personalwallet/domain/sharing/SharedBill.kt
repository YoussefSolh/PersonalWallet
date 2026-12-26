package com.youssefsolh.personalwallet.domain.sharing

import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.domain.util.tidyName
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * One bill for several people. Everybody's part is rounded down to what can be paid in the currency, and whoever has paid
 * the bill takes what is left over. So the parts always make up the total, and nobody owes more than their part.
 */

/** So many friends fit on one bill. */
const val MAX_FRIENDS = 30

/** Nobody has more shares of one bill. */
const val MAX_SHARES = 99

/** What a friend has of a bill. The user has no name in the app and is never one of them. */
data class FriendPart(val person: String, val amount: BigDecimal)

/** A friend with their [shares] of a bill: a family of three has three where everybody else has one. */
data class FriendShares(val person: String, val shares: Int = 1)

/** The parts of a bill that the user has paid. */
data class DividedBill(val total: BigDecimal, val friends: List<FriendPart>) {
    /** What the user has spent. Everything else is lent. */
    val mine: BigDecimal get() = total - friends.fold(BigDecimal.ZERO) { sum, friend -> sum + friend.amount }

    /** Why it can't be stored, or null when it can. */
    val problem: BillProblem?
        get() = when {
            friends.isEmpty() -> BillProblem.NOBODY_ELSE
            friends.any { personKey(it.person).isEmpty() } -> BillProblem.NAME_MISSING
            friends.any { it.amount.signum() <= 0 } -> BillProblem.FRIEND_HAS_NOTHING
            mine.signum() < 0 -> BillProblem.MORE_THAN_TOTAL
            mine.signum() == 0 -> BillProblem.NOTHING_FOR_ME
            else -> null
        }
}

enum class BillProblem { NOBODY_ELSE, NAME_MISSING, FRIEND_HAS_NOTHING, MORE_THAN_TOTAL, NOTHING_FOR_ME }

/** Divides what the user has paid by shares. Equally is one share for each. [decimals] are those of the currency. */
fun divideByShares(total: BigDecimal, decimals: Int, myShares: Int, friends: List<FriendShares>): DividedBill {
    require(myShares > 0 && friends.all { it.shares > 0 }) { "Everybody has a share" }
    val together = myShares + friends.sumOf { it.shares }
    return DividedBill(total, friends.map { FriendPart(it.person, partOf(total, it.shares, together, decimals)) }.onePartEach())
}

/** Divides what the user has paid by what the friends owe. The user has the rest. */
fun divideByAmounts(total: BigDecimal, friends: List<FriendPart>): DividedBill = DividedBill(total, friends.onePartEach())

/** The user's part of a bill for [people] that somebody else has paid, who takes what rounding leaves. */
fun myPartOf(total: BigDecimal, decimals: Int, people: Int): BigDecimal {
    require(people > 0) { "Somebody has to have it" }
    return partOf(total, shares = 1, together = people, decimals = decimals)
}

private fun partOf(total: BigDecimal, shares: Int, together: Int, decimals: Int): BigDecimal =
    (total * BigDecimal(shares)).divide(BigDecimal(together), decimals, RoundingMode.DOWN)

/** Whoever is named twice has both parts, under the name that came first. */
private fun List<FriendPart>.onePartEach(): List<FriendPart> {
    val (named, unnamed) = partition { personKey(it.person).isNotEmpty() }
    return named.groupBy { personKey(it.person) }.values.map { parts ->
        FriendPart(tidyName(parts.first().person), parts.fold(BigDecimal.ZERO) { sum, part -> sum + part.amount })
    } + unnamed
}

/**
 * These amounts for another [whole], in proportion and together exactly that much. Each is what the amounts up to and
 * with it come to, less what those before it come to, so that no cent is lost or added.
 */
fun List<BigDecimal>.inProportionTo(whole: BigDecimal, decimals: Int): List<BigDecimal> {
    val before = fold(BigDecimal.ZERO, BigDecimal::add)
    require(before.signum() > 0) { "There is nothing to go by" }
    var sum = BigDecimal.ZERO
    var given = BigDecimal.ZERO
    return mapIndexed { index, amount ->
        sum += amount
        val upToHere = if (index == lastIndex) whole else (whole * sum).divide(before, decimals, RoundingMode.HALF_UP)
        (upToHere - given).also { given = upToHere }
    }
}
