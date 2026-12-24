package com.youssefsolh.personalwallet.presentation.planning

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** What Planning says about the day of a recurring transaction. */
class NextTextTest {

    private val day = LocalDate.of(2026, 5, 4).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun rule(asksFirst: Boolean) = RecurringTransaction(
        id = "r", amount = BigDecimal("1200"), type = TransactionType.INCOME, description = "Salary", categoryId = "salary",
        fromWalletId = null, toWalletId = "w", frequency = RecurrenceFrequency.MONTHLY, startDate = day, asksFirst = asksFirst
    )

    private fun text(asksFirst: Boolean, daysLeft: Int) = nextText(rule(asksFirst), daysLeft, Locale.US)

    @Test
    fun `a salary comes, it is not due`() {
        assertThat(text(asksFirst = false, daysLeft = 0)).isEqualTo(UiText.Resource(R.string.day_today))
        assertThat(text(asksFirst = false, daysLeft = 1)).isEqualTo(UiText.Resource(R.string.day_tomorrow))
        assertThat(text(asksFirst = false, daysLeft = 9))
            .isEqualTo(UiText.Resource(R.string.recurring_next, listOf(formatDate(day, Locale.US))))
    }

    @Test
    fun `a bill that asks first is due`() {
        assertThat(text(asksFirst = true, daysLeft = 0)).isEqualTo(UiText.Resource(R.string.bill_due_today))
        assertThat(text(asksFirst = true, daysLeft = 9))
            .isEqualTo(UiText.Resource(R.string.bill_due_on, listOf(formatDate(day, Locale.US))))
        assertThat(text(asksFirst = true, daysLeft = -2))
            .isEqualTo(UiText.Resource(R.string.bill_due_since, listOf(formatDate(day, Locale.US))))
    }
}
