package com.youssefsolh.personalwallet.presentation.circles

import android.content.Context
import android.view.View
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.CircleNews
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.LEFT_TO_RIGHT_MARK
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.RIGHT_TO_LEFT_MARK
import com.youssefsolh.personalwallet.domain.util.isRightToLeft
import com.youssefsolh.personalwallet.domain.util.withMarksForIsolates
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

internal fun dayText(day: Long): String = formatDate(LocalDays.start(day))

/** "Mona", "Mona (half a share)" or "Me". */
internal val CircleMember.label: UiText
    get() {
        val who = if (isMe) uiText(R.string.circle_me) else UiText.Plain(name)
        return if (isHalf) uiText(R.string.circle_half_of, who) else who
    }

/** What a notification and the list behind the bell are called. The [amount] is written already where no screen is. */
internal fun titleOf(book: CircleBook, news: CircleNews, amount: Any): UiText = uiText(
    when (news.kind) {
        CircleNews.Kind.PAY_IN -> R.string.notify_circle_pay
        CircleNews.Kind.GET_POT -> R.string.notify_circle_got
        CircleNews.Kind.LIST -> R.string.notify_circle_list
    },
    book.circle.name,
    amount
)

/** Where the circle stands today: "Round 4 of 10", when it starts, or that it is over. */
internal fun CircleBook.standText(today: Long): UiText {
    val closed = circle.closedDay
    val round = roundOn(today)
    return when {
        closed != null -> uiText(R.string.circle_stopped, dayText(closed))
        isOver -> uiText(R.string.circle_ended)
        round == 0 -> uiText(R.string.circle_starts, dayText(circle.startDay))
        else -> uiText(R.string.circle_round, formatCount(round), formatCount(circle.rounds))
    }
}

/** When the user has a turn that is still to come, or that none is decided. Null when there is nothing to wait for. */
internal fun CircleBook.turnText(): UiText? {
    if (isClosed || mine.isEmpty()) return null
    val next = mine.filter { it.place != null && potLeft(it).signum() > 0 }.minByOrNull { it.place ?: 0 }?.place
    return when {
        next != null -> uiText(R.string.circle_my_turn, formatCount(next), dayText(dayOf(next)))
        mine.any { it.place == null } -> uiText(R.string.circle_turn_not_decided)
        else -> null
    }
}

/** What stands between the user and the group. */
internal fun CircleBook.worthText(unit: MoneyUnit): UiText? {
    if (mine.isEmpty()) return null
    val sign = worth.signum()
    val open = UiText.Money(worth.abs(), unit)
    return when {
        givenUp.signum() > 0 -> uiText(R.string.circle_given_up_back, UiText.Money(givenUp, unit))
        givenUp.signum() < 0 -> uiText(R.string.circle_given_up_owed, UiText.Money(givenUp.abs(), unit))
        sign == 0 -> uiText(R.string.circle_even)
        isClosed -> uiText(if (sign > 0) R.string.circle_open_back else R.string.circle_open_owed, open)
        else -> uiText(if (sign > 0) R.string.circle_comes_back else R.string.circle_still_owed, open)
    }
}

internal val CirclePaymentMethod.labelRes: Int
    get() = if (this == CirclePaymentMethod.CASH) R.string.circle_method_cash else R.string.circle_method_transfer

/**
 * The list of a round for the group, as a message. It is written for everybody who reads it, so the user is called by
 * name, or the organiser, and the amounts are there also while they are hidden on this phone.
 */
internal fun CircleBook.message(round: Int, unit: MoneyUnit, context: Context): String {
    val isRightToLeft = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    fun isolated(written: String) = if (isRightToLeft || written.any { it.isRightToLeft() }) ownDirection(written) else written
    fun nameOf(member: CircleMember): String {
        val name = isolated(member.name.ifBlank { context.getString(R.string.circle_message_organiser) })
        return if (member.isHalf) context.getString(R.string.circle_half_of, name) else name
    }

    val open = unpaid(round)
    val paid = members - open.toSet()
    val turn = membersAt(round).joinToString(context.getString(R.string.list_separator), transform = ::nameOf)
    val lines = buildList {
        add(isolated(circle.name))
        add(context.getString(R.string.circle_round, formatCount(round), formatCount(circle.rounds)) + " · " + dayText(dayOf(round)))
        add(context.getString(R.string.circle_message_share, formatOpenly(circle.contribution, unit)))
        if (turn.isNotEmpty()) add(context.getString(R.string.circle_gets, turn))
        add("")
        if (open.isEmpty()) {
            add(context.getString(R.string.circle_all_paid))
        } else {
            add(context.getString(R.string.circle_message_open))
            open.forEach { add("• " + nameOf(it)) }
            if (paid.isNotEmpty()) {
                add("")
                add(context.getString(R.string.circle_message_paid))
                paid.forEach { add("• " + nameOf(it)) }
            }
        }
    }
    return lines.joinToString("\n") { line ->
        // A messenger takes the direction of a line from its first letter, which can be one of a name in another script
        val mark = when {
            line.isEmpty() -> ""
            isRightToLeft -> RIGHT_TO_LEFT_MARK.toString()
            line.any { it.isRightToLeft() } -> LEFT_TO_RIGHT_MARK.toString()
            else -> ""
        }
        mark + line.withMarksForIsolates(isRightToLeft)
    }
}
