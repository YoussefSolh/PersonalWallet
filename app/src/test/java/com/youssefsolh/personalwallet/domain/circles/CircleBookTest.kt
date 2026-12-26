package com.youssefsolh.personalwallet.domain.circles

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.circles.CircleBook.Problem
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class CircleBookTest {

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    private fun circle(start: String = "2026-01-01", rounds: Int = 10, amount: String = "1000", organiser: Boolean = false) = SavingsCircle(
        id = "c", name = "Family", currency = "EGP", contribution = BigDecimal(amount), frequency = RecurrenceFrequency.MONTHLY,
        startDay = day(start), rounds = rounds, isOrganiser = organiser
    )

    private fun member(id: String, place: Int?, half: Boolean = false, me: Boolean = false) =
        CircleMember(id = id, circleId = "c", name = id, isMe = me, place = place, isHalf = half)

    private var count = 0
    private fun paid(member: String, round: Int, amount: String = "1000") =
        CirclePayment("p${count++}", "c", member, round, CirclePaymentDirection.PAID_IN, BigDecimal(amount), day("2026-01-01"))

    private fun got(member: String, round: Int, amount: String = "10000") =
        CirclePayment("p${count++}", "c", member, round, CirclePaymentDirection.GOT_POT, BigDecimal(amount), day("2026-01-01"))

    private fun assertAmount(actual: BigDecimal, expected: String) = assertThat(actual).isEqualToIgnoringScale(BigDecimal(expected))

    @Test
    fun `the 31st is the last day of a shorter month and comes back after it`() {
        val book = CircleBook(circle(start = "2027-12-31"))
        assertThat((1..5).map { LocalDate.ofEpochDay(book.dayOf(it)).toString() })
            .containsExactly("2027-12-31", "2028-01-31", "2028-02-29", "2028-03-31", "2028-04-30").inOrder()
        assertThat(book.lastDay).isEqualTo(day("2028-09-30"))
    }

    @Test
    fun `weeks are counted in days`() {
        val weekly = CircleBook(circle().copy(frequency = RecurrenceFrequency.WEEKLY))
        val second = CircleBook(circle().copy(frequency = RecurrenceFrequency.EVERY_TWO_WEEKS))
        assertThat(weekly.dayOf(10)).isEqualTo(day("2026-03-05"))
        assertThat(second.dayOf(3)).isEqualTo(day("2026-01-29"))
    }

    @Test
    fun `days before 1970 count as well`() {
        assertThat(CircleBook(circle(start = "1969-11-30")).dayOf(2)).isEqualTo(day("1969-12-30"))
    }

    @Test
    fun `there is no round before the first day, and none after the last`() {
        val book = CircleBook(circle(rounds = 3))
        assertThat(book.roundOn(day("2025-12-31"))).isEqualTo(0)
        assertThat(book.roundOn(day("2026-01-01"))).isEqualTo(1)
        assertThat(book.roundOn(day("2026-02-28"))).isEqualTo(2)
        assertThat(book.roundOn(day("2030-01-01"))).isEqualTo(3)
    }

    @Test
    fun `before the turn it is money that comes back, after it money that is owed`() {
        val me = member("me", 3, me = true)
        val before = CircleBook(circle(), listOf(me), listOf(paid("me", 1), paid("me", 2)))
        assertAmount(before.worth, "2000")

        val after = before.copy(payments = before.payments + paid("me", 3) + got("me", 3))
        assertAmount(after.worth, "-7000")

        val end = after.copy(payments = after.payments + (4..10).map { paid("me", it) })
        assertAmount(end.worth, "0")
        assertThat(end.isOver).isTrue()
    }

    @Test
    fun `what others pay is not the user's money`() {
        val book = CircleBook(circle(organiser = true), listOf(member("me", 1, me = true), member("Ali", 2)), listOf(paid("Ali", 1), got("Ali", 2)))
        assertAmount(book.worth, "0")
    }

    @Test
    fun `half a share pays half and gets half`() {
        val me = member("me", 2, half = true, me = true)
        val book = CircleBook(circle(amount = "25"), listOf(me))
        assertAmount(book.shareOf(me), "12.5")
        assertAmount(book.potOf(me), "125")
        assertThat(book.problem(decimals = 2)).isNull()
        assertThat(book.problem(decimals = 0)).isEqualTo(Problem.NOT_TO_BE_HALVED)
    }

    @Test
    fun `two shares pay twice and have two turns`() {
        val book = CircleBook(circle(rounds = 4), listOf(member("a", 1, me = true), member("b", 3, me = true)))
        val plans = book.planned(until = day("2026-12-31"))
        assertThat(plans.filter { it.direction == CirclePaymentDirection.PAID_IN }.map { it.amount.toInt() }).containsExactly(2000, 2000, 2000, 2000)
        assertThat(plans.filter { it.direction == CirclePaymentDirection.GOT_POT }.map { it.round to it.amount.toInt() }).containsExactly(1 to 4000, 3 to 4000)
    }

    @Test
    fun `what was paid is no longer planned, and a part of it leaves the rest`() {
        val me = member("me", 2, me = true)
        val book = CircleBook(circle(), listOf(me), listOf(paid("me", 1), paid("me", 2, "400"), got("me", 2, "9000")))
        assertThat(book.planned(until = day("2026-02-01")).map { Triple(it.round, it.direction, it.amount.toInt()) }).containsExactly(
            Triple(2, CirclePaymentDirection.PAID_IN, 600), Triple(2, CirclePaymentDirection.GOT_POT, 1000)
        )
    }

    @Test
    fun `whoever has not paid is late from the day of the round on`() {
        val ali = member("Ali", 1)
        val mona = member("Mona", 2)
        val book = CircleBook(circle(organiser = true), listOf(ali, mona), listOf(paid("Ali", 1), paid("Mona", 2)))
        assertThat(book.unpaid(1)).containsExactly(mona)
        assertThat(book.openRounds(mona, day("2026-02-01"))).containsExactly(1)
        assertThat(book.openRounds(ali, day("2026-01-31"))).isEmpty()
        assertThat(book.openRounds(ali, day("2026-02-01"))).containsExactly(2)
    }

    @Test
    fun `a circle that has not begun asks for nothing`() {
        val book = CircleBook(circle(start = "2026-05-01"), listOf(member("me", null, me = true)))
        assertThat(book.openRounds(book.mine.single(), day("2026-04-30"))).isEmpty()
        assertThat(book.planned(day("2026-04-30"))).isEmpty()
        assertThat(book.isOver).isFalse()
    }

    @Test
    fun `an organiser is done when everybody is`() {
        val members = listOf(member("me", 1, me = true), member("Ali", 2))
        val mine = listOf(paid("me", 1), paid("me", 2), got("me", 1, "2000"))
        val book = CircleBook(circle(rounds = 2, organiser = true), members, mine)
        assertThat(book.isOver).isFalse()
        assertThat(book.copy(payments = mine + paid("Ali", 1) + paid("Ali", 2) + got("Ali", 2, "2000")).isOver).isTrue()
        assertThat(book.copy(circle = book.circle.copy(isOrganiser = false)).isOver).isTrue()
    }

    @Test
    fun `a group that stops leaves open what is open until the user settles it`() {
        val stopped = CircleBook(
            circle().copy(closedDay = day("2026-03-01")), listOf(member("me", 5, me = true)), listOf(paid("me", 1), paid("me", 2))
        )
        assertAmount(stopped.worth, "2000")
        assertThat(stopped.planned(day("2030-01-01"))).isEmpty()
        assertThat(stopped.isOver).isFalse()

        val partlyBack = stopped.copy(payments = stopped.payments + got("me", 3, "1500"))
        assertAmount(partlyBack.worth, "500")

        val settled = partlyBack.copy(circle = partlyBack.circle.copy(settledDay = day("2026-06-01")))
        assertAmount(settled.worth, "0")
        assertAmount(settled.givenUp, "500")
        assertThat(settled.isOver).isTrue()

        val allBack = partlyBack.copy(payments = partlyBack.payments + got("me", 3, "500"))
        assertThat(allBack.isOver).isTrue()
    }

    @Test
    fun `a circle is not over while something is open between the user and the group`() {
        // From data that was put together elsewhere: the pot is that of four rounds
        val book = CircleBook(
            circle(rounds = 3), listOf(member("me", 1, me = true)), listOf(got("me", 1, "4000"), paid("me", 1), paid("me", 2), paid("me", 3))
        )
        assertAmount(book.worth, "-1000")
        assertThat(book.isOver).isFalse()
        assertThat(book.fewestRounds).isEqualTo(4)
        val stopped = book.copy(circle = book.circle.copy(closedDay = day("2026-04-01")))
        val part = stopped.divideOpen(BigDecimal("1000")).single()
        assertAmount(part.amount, "1000")
        assertThat(stopped.copy(payments = stopped.payments + paid("me", part.round)).isOver).isTrue()
        assertThat(stopped.copy(circle = stopped.circle.copy(settledDay = day("2026-04-02"))).isOver).isTrue()
    }

    // Changing turns

    @Test
    fun `a whole share changes with both halves of a turn`() {
        val ali = member("Ali", 1)
        val halves = listOf(member("Mona", 2, half = true), member("Samir", 2, half = true))
        val book = CircleBook(circle(rounds = 3, organiser = true), halves + ali)
        val target = book.swapTargets(ali, day("2026-01-01")).first { it.place == 2 }
        val swapped = book.swapped(ali, target)
        assertThat(swapped.associate { it.id to it.place }).containsExactly("Ali", 2, "Mona", 1, "Samir", 1)
        // The third turn is still free
        assertThat(book.swapTargets(ali, day("2026-01-01"))).contains(SwapTarget(3, emptyList()))
    }

    @Test
    fun `half a share changes only with a half or into a free half`() {
        val mona = member("Mona", 1, half = true)
        val samir = member("Samir", 3, half = true)
        val book = CircleBook(circle(rounds = 3, organiser = true), listOf(mona, member("Ali", 2), samir))
        assertThat(book.swapTargets(mona, day("2026-01-01"))).containsExactly(SwapTarget(3, listOf(samir)), SwapTarget(3, emptyList()))
    }

    @Test
    fun `a turn that is over can't be changed`() {
        val ali = member("Ali", 1)
        val mona = member("Mona", 2)
        val book = CircleBook(circle(rounds = 3, organiser = true), listOf(ali, mona), listOf(got("Ali", 1)))
        assertThat(book.swapTargets(ali, day("2026-02-01"))).isEmpty()
        assertThat(book.swapTargets(mona, day("2026-02-01")).map { it.place }).containsExactly(3)
    }

    @Test
    fun `one's own turn can move, but not into the past`() {
        val me = member("me", 5, me = true)
        val book = CircleBook(circle(rounds = 6), listOf(me))
        assertThat(book.swapTargets(me, day("2026-03-15")).map { it.place }).containsExactly(3, 4, 6).inOrder()
    }

    @Test
    fun `a turn that was drawn later goes where there is room`() {
        val me = member("me", null, me = true)
        val book = CircleBook(circle(rounds = 3, organiser = true), listOf(me, member("Ali", 1), member("Mona", 2, half = true)))
        assertThat(book.swapTargets(me, day("2026-01-01")).map { it.place }).containsExactly(3)
    }

    // What can be saved

    @Test
    fun `problems are found before saving`() {
        val me = member("me", 1, me = true)
        fun problem(circle: SavingsCircle, vararg members: CircleMember) = CircleBook(circle, members.toList()).problem(2)
        val two = circle(rounds = 2)
        assertThat(problem(two, me)).isNull()
        assertThat(problem(two.copy(name = " "), me)).isEqualTo(Problem.NO_NAME)
        assertThat(problem(circle(amount = "0"), me)).isEqualTo(Problem.NO_AMOUNT)
        assertThat(problem(circle(rounds = 1), me)).isEqualTo(Problem.WRONG_ROUNDS)
        assertThat(problem(two)).isEqualTo(Problem.NO_SHARE)
        assertThat(problem(two, member("Ali", 1))).isEqualTo(Problem.NO_SHARE)
        val list = two.copy(isOrganiser = true)
        assertThat(problem(list, member("Ali", 1))).isNull()
        assertThat(problem(list, member("Ali", 1).copy(name = ""))).isEqualTo(Problem.UNNAMED_MEMBER)
        assertThat(problem(list, me, member("b", null), member("c", null, half = true))).isEqualTo(Problem.TOO_MANY_SHARES)
        assertThat(problem(list, me, member("b", 1, half = true))).isEqualTo(Problem.PLACE_TAKEN)
        assertThat(problem(list, me.copy(place = 3))).isEqualTo(Problem.WRONG_PLACE)
    }
}
