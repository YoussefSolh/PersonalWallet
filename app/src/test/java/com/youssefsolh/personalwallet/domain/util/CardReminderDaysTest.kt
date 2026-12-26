package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.NewBill
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** On which days a bill is mentioned. */
class CardReminderDaysTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private fun day(text: String) = LocalDays.number(time.at(text))

    private fun bill(closing: String, due: String?, open: String = "80") = CardBill(
        firstDay = 0, closingDay = day(closing), dueDay = due?.let(::day), spent = BigDecimal("80"), open = BigDecimal(open)
    )

    private val plain = CardReminderPlan(newBill = NewBill.NOTHING)

    /** The days with a notification until long after the bill was due, or those in the app only. */
    private fun days(bill: CardBill, plan: CardReminderPlan, until: String = "2026-12-31", onPhone: Boolean = true): List<String> {
        val all = (bill.closingDay..day(until)).filter { today ->
            CardReminderDays.of(bill, plan, today).any { it.day == today && it.onPhone == onPhone }
        }
        return all.map { java.time.LocalDate.ofEpochDay(it).toString() }
    }

    @Test
    fun `three days before, on the day, and once more the day after`() {
        assertThat(days(bill("2026-03-05", "2026-03-20"), plain)).containsExactly("2026-03-17", "2026-03-20", "2026-03-21").inOrder()
    }

    @Test
    fun `several days in advance, over the end of a month`() {
        assertThat(days(bill("2026-02-10", "2026-03-02"), plain.copy(daysBefore = setOf(14, 7, 1))))
            .containsExactly("2026-02-16", "2026-02-23", "2026-03-01", "2026-03-03").inOrder()
        // In a leap year there is one day more
        assertThat(days(bill("2028-02-10", "2028-03-01"), plain.copy(daysBefore = setOf(1)), until = "2028-04-01"))
            .containsExactly("2028-02-29", "2028-03-02").inOrder()
    }

    @Test
    fun `never before the bill is made, but then at once and only once`() {
        assertThat(days(bill("2026-03-15", "2026-03-20"), plain.copy(daysBefore = setOf(14, 7, 0))))
            .containsExactly("2026-03-16", "2026-03-20", "2026-03-21").inOrder()
    }

    @Test
    fun `every day until it is paid begins on the due day`() {
        assertThat(days(bill("2026-03-05", "2026-03-20"), plain.copy(untilPaid = true), until = "2026-03-24"))
            .containsExactly("2026-03-17", "2026-03-20", "2026-03-21", "2026-03-22", "2026-03-23", "2026-03-24").inOrder()
    }

    @Test
    fun `a new bill is told of in the app, or with a notification, or not at all`() {
        val bill = bill("2026-03-05", null)
        assertThat(days(bill, plain)).isEmpty()
        assertThat(days(bill, plain, onPhone = false)).isEmpty()
        assertThat(days(bill, plain.copy(newBill = NewBill.IN_APP))).isEmpty()
        assertThat(days(bill, plain.copy(newBill = NewBill.IN_APP), onPhone = false)).containsExactly("2026-03-06")
        assertThat(days(bill, plain.copy(newBill = NewBill.NOTIFY))).containsExactly("2026-03-06")
    }

    @Test
    fun `only in the app means that there is no notification`() {
        val plan = plain.copy(newBill = NewBill.NOTIFY, kind = AlertKind.IN_APP, untilPaid = true)
        assertThat(days(bill("2026-03-05", "2026-03-20"), plan)).isEmpty()
        assertThat(days(bill("2026-03-05", "2026-03-20"), plan, onPhone = false, until = "2026-03-21")).hasSize(4)
    }

    @Test
    fun `nothing about a bill that is paid, that is not made yet, or while it is switched off`() {
        val plan = CardReminderPlan(newBill = NewBill.NOTIFY, untilPaid = true)
        assertThat(CardReminderDays.of(bill("2026-03-05", "2026-03-20", open = "0"), plan, day("2026-03-20"))).isEmpty()
        assertThat(CardReminderDays.of(bill("2026-03-05", "2026-03-20"), plan, day("2026-03-05"))).isEmpty()
        assertThat(CardReminderDays.of(bill("2026-03-05", "2026-03-20"), plan.copy(isOn = false), day("2026-03-20"))).isEmpty()
    }

    @Test
    fun `one that was put off comes back on that day`() {
        val bill = bill("2026-03-05", "2026-03-20")
        assertThat(CardReminderDays.of(bill, plain, day("2026-03-18"), putOffTo = day("2026-03-18"))).contains(Mention(day("2026-03-18"), true))
        assertThat(CardReminderDays.of(bill, plain, day("2026-03-17"), putOffTo = day("2026-03-18")).map { it.day }).containsExactly(day("2026-03-17"))
    }
}
