package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.circles.CircleFormUiState
import com.youssefsolh.personalwallet.presentation.circles.CircleMoney
import com.youssefsolh.personalwallet.presentation.circles.CirclePaymentUiState
import com.youssefsolh.personalwallet.presentation.circles.CircleRow
import com.youssefsolh.personalwallet.presentation.circles.CircleUiState
import com.youssefsolh.personalwallet.presentation.circles.CirclesUiState
import com.youssefsolh.personalwallet.presentation.circles.FormShare
import java.math.BigDecimal
import java.util.TimeZone

/** Savings circles as of [SampleData.NOW], for the pictures. */
object CircleSampleData {

    private val today = LocalDays.number(SampleData.NOW, TimeZone.getTimeZone("UTC"))
    private val unit = SampleData.usd.unit

    /** Three weeks ago, so that today is the day of the fourth round. */
    private val start = today - 21

    private fun circle(id: String, name: String, organiser: Boolean) = SavingsCircle(
        id = id, name = name, currency = "USD", contribution = BigDecimal("100"), frequency = RecurrenceFrequency.WEEKLY,
        startDay = start, rounds = 6, isOrganiser = organiser, createdAt = 0L, updatedAt = 0L
    )

    private fun member(circle: String, id: String, name: String, place: Int?, half: Boolean = false, me: Boolean = false) =
        CircleMember(id, circle, name, isMe = me, place = place, isHalf = half, createdAt = 0L)

    private fun CircleBook.paid(member: String, vararg rounds: Int, method: CirclePaymentMethod? = null): CircleBook {
        val share = shareOf(members.first { it.id == member })
        return copy(
            payments = payments + rounds.map {
                CirclePayment("$member-$it", circle.id, member, it, CirclePaymentDirection.PAID_IN, share, dayOf(it), method = method, createdAt = it.toLong())
            }
        )
    }

    private fun CircleBook.got(member: String): CircleBook {
        val share = members.first { it.id == member }
        val round = share.place ?: 1
        return copy(
            payments = payments + CirclePayment(
                "$member-pot", circle.id, member, round, CirclePaymentDirection.GOT_POT, potOf(share), dayOf(round), createdAt = 0L
            )
        )
    }

    private fun own(name: String, place: Int?) =
        CircleBook(circle("own", name, organiser = false), listOf(member("own", "me", "", place, me = true)))

    private fun organised(name: String, names: List<String>) = CircleBook(
        circle("list", name, organiser = true),
        listOf(
            member("list", "a", names[0], 1), member("list", "b", names[1], 2), member("list", "me", names[2], 3, me = true),
            member("list", "c", names[3], 4), member("list", "d", names[4], 5, half = true), member("list", "e", names[5], 5, half = true),
            member("list", "f", names[0], 6)
        )
    )
        .paid("a", 1, 2, 3, 4, method = CirclePaymentMethod.CASH).paid("f", 1, 2, 3, 4, method = CirclePaymentMethod.CASH)
        .paid("b", 1, 2, 3).paid("me", 1, 2, 3).paid("c", 1, 2, 3, 4, method = CirclePaymentMethod.TRANSFER)
        .paid("d", 1, 2, 3).paid("e", 1, 2, 3, 4)
        .got("a").got("b").got("me")

    private val english = listOf("Ali", "Mona", "Sara", "Samir", "Huda", "Omar")
    private val arabic = listOf("علي", "منى", "سارة", "سمير", "هدى", "عمر")

    private fun ownState(name: String) = CircleUiState(book = own(name, 5).paid("me", 1, 2, 3), unit = unit, today = today, shownRound = 4, isLoading = false)

    /** Before the turn, with a payment that is due today. */
    val own = ownState("Colleagues")
    val ownInArabic = ownState("جمعية الزملاء")

    private fun listState(name: String, names: List<String>) =
        CircleUiState(book = organised(name, names), unit = unit, today = today, shownRound = 4, isLoading = false)

    /** Of somebody who keeps the list, and has got the money already. */
    val organised = listState("Family", english)
    val organisedInArabic = listState("جمعية العائلة", arabic)

    /** The group has stopped, and the user has not got back what they paid in. */
    val stopped = own.copy(book = own.book!!.let { it.copy(circle = it.circle.copy(closedDay = today)) })

    private fun list(own: CircleUiState, organised: CircleUiState, ended: String) = CirclesUiState(
        running = listOf(CircleRow(own.book!!, unit), CircleRow(organised.book!!, unit)),
        ended = listOf(CircleRow(own(ended, 1).let { it.copy(circle = it.circle.copy(closedDay = today - 90)) }, unit)),
        today = today,
        isLoading = false
    )

    val list = list(own, organised, "Neighbours")
    val listInArabic = list(ownInArabic, organisedInArabic, "جمعية الجيران")
    val empty = CirclesUiState(today = today, isLoading = false)

    private val forms = CircleFormUiState(
        currencies = listOf(SampleData.usd), wallets = SampleData.wallets, wallet = SampleData.wallets.first(), today = today, startDay = today, isLoading = false
    )

    /** As it opens for a new one. */
    val newForm = forms.copy(shares = listOf(FormShare("me", isMe = true)))

    private fun filledForm(name: String, names: List<String>) = forms.copy(
        name = name, amount = "100", startDay = today - 40, rounds = "3", isOrganiser = true,
        shares = listOf(FormShare("me", names[2], isMe = true, place = 1), FormShare("a", names[0], isHalf = true, place = 2), FormShare("b", names[1], place = null))
    )

    /** With a list, half a share and a turn that is still open. */
    val form = filledForm("Family", english)
    val formInArabic = filledForm("جمعية العائلة", arabic)

    val payIn = CirclePaymentUiState(
        book = own.book, money = CircleMoney.PAY_IN, round = 4, unit = unit, wallets = SampleData.wallets.filter { it.currency == "USD" },
        wallet = SampleData.wallets.first(), amount = "100", day = today, isLoading = false
    )

    /** A week later, on the day of the turn. */
    val getPot = payIn.copy(
        book = own.book!!.paid("me", 4), money = CircleMoney.GET_POT, round = 5, amount = "600", day = today + 7, isKeptBack = true
    )
}
