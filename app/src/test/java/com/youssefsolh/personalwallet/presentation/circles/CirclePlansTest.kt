package com.youssefsolh.personalwallet.presentation.circles

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What savings circles bring into the forecasts. */
class CirclePlansTest {

    @get:Rule
    val time = FixedTime("Africa/Cairo")

    private val circles = FakeCircles()
    private val plans = CirclePlans(circles)

    private fun day(date: String) = LocalDays.number(time.at(date))

    // Only once the rule has set the time zone
    private val circle by lazy {
        SavingsCircle(
            "c", "Family", "EGP", BigDecimal("1000"), RecurrenceFrequency.MONTHLY, day("2026-01-31"), rounds = 4, walletId = "cash"
        )
    }

    private suspend fun add(circle: SavingsCircle = this.circle) =
        circles.insert(circle, listOf(CircleMember("me", "c", "", isMe = true, place = 2), CircleMember("Ali", "c", "Ali", place = 1)))

    private suspend fun planned(now: String, until: String) = plans.observe({ time.at(now) }, day(until)).first()
        .map { "${java.time.LocalDate.ofEpochDay(it.day)} ${if (it.isIncome) "+" else "-"}${it.amount.toInt()}" }

    @Test
    fun `payments go out and the pot comes in, each on its day`() = runTest {
        add()
        assertThat(planned("2026-01-15", "2026-04-29"))
            .containsExactly("2026-01-31 -1000", "2026-02-28 -1000", "2026-02-28 +4000", "2026-03-31 -1000").inOrder()
        with(plans.observe({ time.at("2026-01-15") }, day("2026-01-31")).first().single()) {
            assertThat(currency).isEqualTo("EGP")
            assertThat(walletId).isEqualTo("cash")
            assertThat(destination).isEqualTo(CircleRoute("c"))
        }
    }

    @Test
    fun `what the user is late with still counts, a pot that is late does not`() = runTest {
        add()
        circles.insertPayments(listOf(CirclePayment("p", "c", "me", 1, CirclePaymentDirection.PAID_IN, BigDecimal("1000"), circle.startDay)))
        assertThat(planned("2026-03-05", "2026-03-31")).containsExactly("2026-02-28 -1000", "2026-03-31 -1000").inOrder()
    }

    @Test
    fun `nothing is planned in a group that has stopped`() = runTest {
        add(circle.copy(closedDay = day("2026-02-10")))
        assertThat(planned("2026-02-11", "2026-12-31")).isEmpty()
    }
}
