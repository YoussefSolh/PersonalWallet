package com.youssefsolh.personalwallet.domain.circles

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackedUpReminders
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class WeeklyCircleTest {
    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    @Test
    fun `a weekly circle with a week in advance has one of each kind`() {
        val circle = SavingsCircle(
            id = "c", name = "Family", currency = "USD", contribution = BigDecimal("100"), frequency = RecurrenceFrequency.WEEKLY,
            startDay = day("2026-01-10"), rounds = 6
        )
        val book = CircleBook(circle, listOf(CircleMember("me", "c", "", isMe = true, place = 2)))
        val told = book.toldOn(day("2026-01-10")..day("2026-01-10"), 7).map { "${it.kind} ${it.round}" }
        assertThat(told).containsExactly("PAY_IN 1")
    }

    @Test
    fun `an older copy with low balances off`() {
        assertThat(BackedUpReminders(lowBalance = false).over(ReminderSettings()).runsShort).isFalse()
    }
}
