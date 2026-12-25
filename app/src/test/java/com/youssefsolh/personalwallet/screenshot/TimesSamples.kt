package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import java.math.BigDecimal

/** Recurring transactions that run a number of times, made of those in [PlanningSampleData]. */
object TimesSamples {
    private const val DAY = 24L * 60 * 60 * 1000

    private fun RecurringRow.running(times: Int, done: Int, name: String, amount: String): RecurringRow {
        val schedule = RuleSchedule.goingOnWith(rule.nextDate, rule.frequency, done)
        return copy(
            rule = rule.copy(
                description = name, amount = BigDecimal(amount), startDate = schedule.start, nextIndex = done,
                endDate = schedule.lastOf(times)
            )
        )
    }

    val list: RecurringListUiState by lazy {
        PlanningSampleData.recurring.let { state ->
            state.copy(
                due = listOf(state.due[1].running(times = 24, done = 23, name = "Phone", amount = "25.00")),
                next = listOf(
                    state.next[0].running(times = 12, done = 3, name = "Sofa", amount = "100.00"),
                    state.next[1].running(times = 6, done = 0, name = "Scholarship", amount = "400.00"),
                    state.next[2].running(times = 10, done = 4, name = "", amount = "150.00")
                )
            )
        }
    }

    /** A sofa in twelve instalments, of which three are paid. */
    val edit: EditRecurringUiState by lazy {
        val next = SampleData.NOW + 5 * DAY
        PlanningSampleData.editRecurring.copy(
            description = "Sofa", amount = "100.00", asksFirst = false, nextDate = next, endDate = null, times = "12",
            storedSchedule = RuleSchedule.goingOnWith(next, RecurrenceFrequency.MONTHLY, done = 3)
        )
    }

    val new: EditRecurringUiState by lazy { edit.copy(isEditMode = false, storedSchedule = null) }

    /** The same with a last day: then the number is what follows from it. */
    val untilDay: EditRecurringUiState by lazy { new.copy(times = "", endDate = SampleData.NOW + 200 * DAY) }
}
