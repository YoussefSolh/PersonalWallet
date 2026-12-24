package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.GoalPlan
import com.youssefsolh.personalwallet.domain.model.GoalStep
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

class GoalPlannerTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long = Calendar.getInstance(utc).apply {
        clear()
        set(year, month - 1, day, hour, 0, 0)
    }.timeInMillis

    /** The last moment of a day, which is what the form stores. */
    private fun until(year: Int, month: Int, day: Int): Long = at(year, month, day, 0) + DAY - 1

    private fun goal(target: String, created: Long, date: Long?, saved: String = "0", decimals: Int = 2) = Wallet(
        id = "g", name = "🏖️ Holiday", balance = BigDecimal(saved), openingBalance = BigDecimal(saved), kind = WalletKind.SAVINGS,
        goalAmount = BigDecimal(target), goalDate = date, createdAt = created, currencyDecimals = decimals
    )

    private fun transfer(amount: String, time: Long, isIn: Boolean = true) = Transaction(
        id = "t$time$amount", amount = BigDecimal(amount), type = TransactionType.TRANSFER, description = "",
        categoryId = SystemCategories.TRANSFER, fromWalletId = if (isIn) "w" else "g", toWalletId = if (isIn) "g" else "w", timestamp = time
    )

    /** The goal with these transfers in its balance. */
    private fun planWith(goal: Wallet, now: Long, vararg history: Transaction): GoalPlan? {
        val changes = history.asList().changesByWallet()["g"] ?: BigDecimal.ZERO
        return GoalPlanner.plan(goal.copy(balance = goal.balance + changes), history.asList(), now, utc)
    }

    @Test
    fun `months are counted the way people count them`() {
        val expected = listOf(
            Triple(at(2026, 12, 24), until(2027, 7, 1), 6),
            Triple(at(2026, 12, 24), until(2027, 12, 24), 12),
            Triple(at(2027, 1, 5), until(2027, 12, 31), 12),
            Triple(at(2027, 1, 1), until(2027, 7, 1), 6),
            Triple(at(2027, 1, 14), until(2027, 7, 14), 6),
            Triple(at(2027, 1, 20), until(2027, 6, 10), 5),
            Triple(at(2027, 1, 31), until(2027, 4, 30), 3),
            Triple(at(2028, 2, 29), until(2029, 2, 28), 12)
        )
        for ((created, date, months) in expected) {
            val plan = planWith(goal("1200", created, date), created)!!
            assertWithMessage("months until $date").that(plan.stepsLeft).isEqualTo(months)
            assertThat(plan.step).isEqualTo(GoalStep.MONTH)
            assertThat(plan.part * BigDecimal(months)).isAtLeast(BigDecimal("1200"))
            assertThat((plan.part - BigDecimal("0.01")) * BigDecimal(months)).isLessThan(BigDecimal("1200"))
        }
    }

    @Test
    fun `the part of a month stays the same after it was put aside`() {
        val goal = goal("1200", at(2027, 1, 5), until(2027, 12, 31))
        val before = planWith(goal, at(2027, 1, 10))!!
        assertThat(before.part).isEqualTo(BigDecimal("100.00"))
        assertThat(before.leftNow).isEqualTo(BigDecimal("100.00"))
        assertThat(before.isDoneForNow).isFalse()

        val some = planWith(goal, at(2027, 1, 20), transfer("60", at(2027, 1, 10)))!!
        assertThat(some.part).isEqualTo(BigDecimal("100.00"))
        assertThat(some.leftNow).isEqualTo(BigDecimal("40.00"))
        assertThat(some.suggestion).isEqualTo(BigDecimal("40.00"))

        val done = planWith(goal, at(2027, 1, 20), transfer("60", at(2027, 1, 10)), transfer("40", at(2027, 1, 15)))!!
        assertThat(done.part).isEqualTo(BigDecimal("100.00"))
        assertThat(done.isDoneForNow).isTrue()
        // Whoever wants to put more aside is offered the part again
        assertThat(done.suggestion).isEqualTo(BigDecimal("100.00"))

        val nextMonth = planWith(goal, at(2027, 2, 1), transfer("100", at(2027, 1, 10)))!!
        assertThat(nextMonth.part).isEqualTo(BigDecimal("100.00"))
        assertThat(nextMonth.leftNow).isEqualTo(BigDecimal("100.00"))
        assertThat(nextMonth.stepsLeft).isEqualTo(11)
    }

    @Test
    fun `a goal made late in a month starts with the next one`() {
        val goal = goal("1200", at(2026, 12, 24), until(2027, 7, 1))
        val plan = planWith(goal, at(2026, 12, 25))!!
        assertThat(plan.part).isEqualTo(BigDecimal("200.00"))
        // Nothing is asked for this month, and nothing is done either
        assertThat(plan.leftNow).isNull()
        assertThat(plan.isDoneForNow).isFalse()
        assertThat(plan.suggestion).isEqualTo(BigDecimal("200.00"))
        // Nobody is behind because of that
        with(planWith(goal, at(2027, 1, 31))!!) {
            assertThat(isOnTrack).isTrue()
            assertThat(part).isEqualTo(BigDecimal("200.00"))
        }
    }

    @Test
    fun `whoever leaves out a month is behind, and the other parts grow`() {
        val goal = goal("1200", at(2027, 1, 1), until(2027, 12, 31))
        assertThat(planWith(goal, at(2027, 1, 31))!!.isOnTrack).isTrue()

        val behind = planWith(goal, at(2027, 2, 2))!!
        assertThat(behind.isOnTrack).isFalse()
        assertThat(behind.behind).isEqualTo(BigDecimal("100.00"))
        assertThat(behind.part).isEqualTo(BigDecimal("109.10"))

        // Caught up
        val again = planWith(goal, at(2027, 2, 3), transfer("200", at(2027, 2, 2)))!!
        assertThat(again.isOnTrack).isTrue()
        assertThat(again.behind.signum()).isEqualTo(0)
    }

    @Test
    fun `more than planned makes the next parts smaller`() {
        val goal = goal("1200", at(2027, 1, 1), until(2027, 12, 31))
        val now = planWith(goal, at(2027, 1, 20), transfer("320", at(2027, 1, 10)))!!
        assertThat(now.part).isEqualTo(BigDecimal("100.00"))
        assertThat(now.isDoneForNow).isTrue()
        assertThat(planWith(goal, at(2027, 2, 1), transfer("320", at(2027, 1, 10)))!!.part).isEqualTo(BigDecimal("80.00"))
    }

    @Test
    fun `money that was taken out is spread over what is left`() {
        val goal = goal("1200", at(2027, 1, 1), until(2027, 12, 31))
        val plan = planWith(
            goal, at(2027, 7, 20),
            transfer("600", at(2027, 6, 1)), transfer("120", at(2027, 7, 10), isIn = false)
        )!!
        assertThat(plan.stepsLeft).isEqualTo(6)
        assertThat(plan.part).isEqualTo(BigDecimal("120.00"))
        assertThat(plan.leftNow).isEqualTo(BigDecimal("120.00"))
        assertThat(plan.behind).isEqualTo(BigDecimal("120.00"))
    }

    @Test
    fun `money that was there at the start counts`() {
        val goal = goal("1200", at(2027, 1, 1), until(2027, 12, 31), saved = "600")
        val plan = planWith(goal, at(2027, 1, 2))!!
        assertThat(plan.part).isEqualTo(BigDecimal("50.00"))
        assertThat(plan.isOnTrack).isTrue()
        assertThat(planWith(goal, at(2027, 3, 1))!!.behind).isEqualTo(BigDecimal("100.00"))
    }

    @Test
    fun `the last eight weeks are counted in weeks`() {
        val goal = goal("1200", at(2027, 1, 1), until(2027, 7, 1))
        val saved = transfer("800", at(2027, 4, 1))
        assertThat(planWith(goal, at(2027, 5, 6), saved)!!.step).isEqualTo(GoalStep.MONTH)

        val close = planWith(goal, at(2027, 5, 7), saved)!!
        assertThat(close.step).isEqualTo(GoalStep.WEEK)
        assertThat(close.stepsLeft).isEqualTo(8)
        assertThat(close.part).isEqualTo(BigDecimal("50.00"))
        assertThat(close.isOnTrack).isTrue()
    }

    @Test
    fun `a goal for the next weeks is counted in weeks from the start`() {
        // Four weeks, from a Monday to a Monday
        val goal = goal("100", at(2027, 3, 1), until(2027, 3, 29))
        val plan = planWith(goal, at(2027, 3, 1))!!
        assertThat(plan.step).isEqualTo(GoalStep.WEEK)
        assertThat(plan.stepsLeft).isEqualTo(4)
        assertThat(plan.part).isEqualTo(BigDecimal("25.00"))
        assertThat(planWith(goal, at(2027, 3, 10))!!.isOnTrack).isFalse()
    }

    @Test
    fun `in the last step everything that is missing is asked for`() {
        val goal = goal("100", at(2027, 3, 1), until(2027, 3, 29), saved = "70")
        val plan = planWith(goal, at(2027, 3, 29))!!
        assertThat(plan.stepsLeft).isEqualTo(1)
        assertThat(plan.part).isEqualTo(BigDecimal("30.00"))
        assertThat(plan.suggestion).isEqualTo(BigDecimal("30.00"))
    }

    @Test
    fun `a date tomorrow and a date today still work`() {
        val now = at(2027, 3, 10)
        for (date in listOf(until(2027, 3, 10), until(2027, 3, 11))) {
            val plan = planWith(goal("100", now, date), now)!!
            assertThat(plan.stepsLeft).isEqualTo(1)
            assertThat(plan.part).isEqualTo(BigDecimal("100.00"))
            assertThat(plan.isOnTrack).isTrue()
        }
    }

    @Test
    fun `there is no plan without a date, after it, without an amount, or when nothing is missing`() {
        val start = at(2027, 1, 1)
        assertThat(planWith(goal("100", start, date = null), start)).isNull()
        assertThat(planWith(goal("100", start, until(2027, 2, 1)), at(2027, 2, 2))).isNull()
        assertThat(planWith(goal("100", start, until(2027, 2, 1)), at(2027, 2, 1))).isNotNull()
        assertThat(planWith(goal("100", start, until(2027, 6, 1), saved = "100"), start)).isNull()
        assertThat(planWith(goal("100", start, until(2027, 6, 1), saved = "120"), start)).isNull()
        assertThat(planWith(goal("0", start, until(2027, 6, 1)), start)).isNull()
        assertThat(planWith(goal("1", start, until(2027, 6, 1)).copy(goalAmount = null), start)).isNull()
    }

    @Test
    fun `parts are rounded up to what the currency has`() {
        val start = at(2027, 1, 1)
        fun part(target: String, decimals: Int) = planWith(goal(target, start, until(2027, 4, 1), decimals = decimals), start)!!.part
        assertThat(part("100", 2)).isEqualTo(BigDecimal("33.34"))
        assertThat(part("100", 0)).isEqualTo(BigDecimal("34"))
        assertThat(part("10000000", 0)).isEqualTo(BigDecimal("3333334"))
        // Three decimals would be nothing one could hand over
        assertThat(part("100", 3)).isEqualTo(BigDecimal("33.34"))
    }

    @Test
    fun `a new date starts a new plan with what is there`() {
        // Half a year without saving anything, then the date is moved
        val old = goal("1200", at(2027, 1, 1), until(2027, 7, 1), saved = "200")
        assertThat(planWith(old, at(2027, 5, 1))!!.isOnTrack).isFalse()

        val moved = old.copy(createdAt = at(2027, 7, 1), goalDate = until(2027, 12, 31))
        val plan = planWith(moved, at(2027, 7, 2))!!
        assertThat(plan.isOnTrack).isTrue()
        assertThat(plan.stepsLeft).isEqualTo(6)
        assertThat(plan.part).isEqualTo(BigDecimal("166.67"))
    }

    @Test
    fun `a month can start on pay day`() {
        // From the 27th to the 26th
        val monthOf = { moment: Long ->
            val shifted = ReportBuckets.unitContaining(moment - 26 * DAY, ReportGranularity.MONTH, utc)
            val next = ReportBuckets.unitContaining(shifted.end + 1, ReportGranularity.MONTH, utc)
            ReportBuckets.Range(shifted.start + 26 * DAY, next.start + 26 * DAY - 1)
        }
        val goal = goal("600", at(2027, 1, 27), until(2027, 7, 27))
        val paid = goal.copy(balance = BigDecimal("100"))
        val history = listOf(transfer("100", at(2027, 1, 28)))
        // Still the same month on 26 February, a new one on the 27th
        assertThat(GoalPlanner.plan(paid, history, at(2027, 2, 26), utc, monthOf)!!.isDoneForNow).isTrue()
        assertThat(GoalPlanner.plan(paid, history, at(2027, 2, 27), utc, monthOf)!!.leftNow).isEqualTo(BigDecimal("100.00"))
    }

    @Test
    fun `whoever follows the plan is always on track and there in time`() {
        val starts = listOf(at(2026, 12, 24), at(2027, 1, 1), at(2027, 1, 16), at(2027, 1, 31), at(2028, 2, 29, 23), at(2027, 6, 14, 0))
        val lengths = listOf(1, 6, 13, 30, 55, 56, 57, 61, 75, 100, 183, 365, 400)
        for (start in starts) for (length in lengths) for (atEnd in listOf(false, true)) {
            follow(start, length, atEnd)
        }
    }

    /** Puts aside what is asked for, on the first day it is asked for or on the last one of the step. */
    private fun follow(start: Long, days: Int, atEnd: Boolean) {
        val what = "from $start for $days days, at the end: $atEnd"
        val date = start - Math.floorMod(start, DAY) + days * DAY + DAY - 1
        var goal = goal("999.99", start, date)
        val history = mutableListOf<Transaction>()
        var now = start
        while (now <= date) {
            val plan = GoalPlanner.plan(goal, history, now, utc) ?: break
            assertWithMessage("on track at $now, $what").that(plan.isOnTrack).isTrue()
            val unit = if (plan.step == GoalStep.MONTH) ReportGranularity.MONTH else ReportGranularity.WEEK
            val isLastDay = now + DAY > minOf(ReportBuckets.unitContaining(now, unit, utc).end, date)
            val amount = plan.leftNow ?: if (now + DAY > date) plan.part else BigDecimal.ZERO
            if (amount.signum() > 0 && (!atEnd || isLastDay)) {
                history += transfer(amount.toPlainString(), now)
                goal = goal.copy(balance = goal.balance + amount)
            }
            now += DAY
        }
        assertWithMessage("reached, $what").that(goal.balance).isAtLeast(BigDecimal("999.99"))
        assertWithMessage("not much more, $what").that(goal.balance).isLessThan(BigDecimal("1000.50"))
    }

    @Test
    fun `a date in the far future does not keep anyone waiting`() {
        val start = at(2027, 1, 1)
        val plan = planWith(goal("1200", start, until(9999, 12, 31)), start)!!
        assertThat(plan.part).isEqualTo(BigDecimal("1.00"))
        // And one before the goal was made, from a clock that was wrong
        assertThat(planWith(goal("1200", at(2028, 1, 1), until(2027, 2, 1)), start)!!.part).isEqualTo(BigDecimal("1200.00"))
    }

    @Test
    fun `a regular transfer brings the rest in equal parts`() {
        val goal = goal("1000", at(2027, 1, 1), until(2027, 7, 1))
        fun part(first: Long, frequency: RecurrenceFrequency) =
            GoalPlanner.regularPart(goal, BigDecimal("1000"), until(2027, 7, 1), first, frequency)
        // The first of the months from January to July
        assertThat(part(at(2027, 1, 1), RecurrenceFrequency.MONTHLY)).isEqualTo(BigDecimal("142.86"))
        assertThat(part(at(2027, 6, 30), RecurrenceFrequency.MONTHLY)).isEqualTo(BigDecimal("1000.00"))
        assertThat(part(at(2027, 6, 17), RecurrenceFrequency.WEEKLY)).isEqualTo(BigDecimal("333.34"))
        assertThat(part(at(2027, 7, 2), RecurrenceFrequency.WEEKLY)).isNull()
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
