package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.presentation.planning.BillActions
import com.youssefsolh.personalwallet.presentation.planning.BillContent
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetActions
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetContent
import com.youssefsolh.personalwallet.presentation.planning.MonthStartDialog
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsActions
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringContent
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListContent
import com.youssefsolh.personalwallet.domain.util.Periods
import androidx.compose.runtime.Composable
import org.junit.Test
import java.util.TimeZone

/** The pictures of budgets, bills, reminders and the Planning tab. */
class PlanningPicturesTest : ScreenPictures() {

    @Composable
    private fun Planning() = PlanningContent(state = PlanningSampleData.planning, onOpen = {})

    @Test
    fun planning() = capture("planning") { Planning() }

    @Test
    fun planningArabic() = captureArabic("planning") { Planning() }

    @Test
    fun planningLargeText() = captureLargeText("planning") { Planning() }

    @Test
    fun planningEmpty() = capture("planning_empty") { PlanningContent(state = PlanningSampleData.planningEmpty, onOpen = {}) }

    @Composable
    private fun Budgets() = BudgetsContent(state = PlanningSampleData.budgets, actions = BudgetsActions(), onNavigateBack = {})

    @Test
    fun budgets() = capture("budgets") { Budgets() }

    @Test
    fun budgetsArabic() = captureArabic("budgets") { Budgets() }

    @Test
    fun budgetsLargeText() = captureLargeText("budgets") { Budgets() }

    @Composable
    private fun NewBudget() = EditBudgetContent(state = PlanningSampleData.newBudget, actions = EditBudgetActions(), onNavigateBack = {})

    @Test
    fun newBudget() = capture("budget_new") { NewBudget() }

    @Test
    fun newBudgetArabic() = captureArabic("budget_new") { NewBudget() }

    @Test
    fun newBudgetLargeText() = captureLargeText("budget_new") { NewBudget() }

    @Test
    fun editBudget() = capture("budget_edit") {
        EditBudgetContent(state = PlanningSampleData.editBudget, actions = EditBudgetActions(), onNavigateBack = {})
    }

    @Composable
    private fun Recurring() =
        RecurringListContent(state = PlanningSampleData.recurring, actions = RecurringListActions(), onNavigateBack = {})

    @Test
    fun recurring() = capture("recurring") { Recurring() }

    @Test
    fun recurringArabic() = captureArabic("recurring") { Recurring() }

    @Test
    fun recurringLargeText() = captureLargeText("recurring") { Recurring() }

    /** Months without the app, or a clock that is wrong. */
    @Composable
    private fun Backlog() = RecurringListContent(
        state = PlanningSampleData.afterLongTime,
        actions = RecurringListActions(),
        onNavigateBack = {}
    )

    @Test
    fun recurringBacklog() = capture("recurring_backlog") { Backlog() }

    @Test
    fun recurringBacklogArabic() = captureArabic("recurring_backlog") { Backlog() }

    @Test
    fun recurringBacklogLargeText() = captureLargeText("recurring_backlog") { Backlog() }

    @Test
    fun editRecurring() = capture("edit_recurring") {
        EditRecurringContent(state = PlanningSampleData.editRecurring, actions = EditRecurringActions(), onNavigateBack = {})
    }

    @Composable
    private fun Bill() = BillContent(state = PlanningSampleData.bill, actions = BillActions(), onNavigateBack = {})

    @Test
    fun bill() = capture("bill") { Bill() }

    @Test
    fun billArabic() = captureArabic("bill") { Bill() }

    @Test
    fun billLargeText() = captureLargeText("bill") { Bill() }

    /** Both name the card with its account. */
    @Composable
    private fun RecurringWithCard() =
        EditRecurringContent(state = PlanningSampleData.editRecurringWithCard, actions = EditRecurringActions(), onNavigateBack = {})

    @Test
    fun recurringWithCard() = capture("edit_recurring_debit_card") { RecurringWithCard() }

    @Test
    fun recurringWithCardArabic() = captureArabic("edit_recurring_debit_card") { RecurringWithCard() }

    @Test
    fun recurringWithCardLargeText() = captureLargeText("edit_recurring_debit_card") { RecurringWithCard() }

    @Composable
    private fun RecurringWithCardOff() =
        EditRecurringContent(state = PlanningSampleData.editRecurringWithCardOff, actions = EditRecurringActions(), onNavigateBack = {})

    @Test
    fun recurringWithCardOff() = capture("edit_recurring_card_off") { RecurringWithCardOff() }

    @Test
    fun recurringWithCardOffArabic() = captureArabic("edit_recurring_card_off") { RecurringWithCardOff() }

    @Test
    fun recurringWithCardOffLargeText() = captureLargeText("edit_recurring_card_off") { RecurringWithCardOff() }

    @Test
    fun billWithCard() = capture("bill_debit_card") {
        BillContent(state = PlanningSampleData.billWithCard, actions = BillActions(), onNavigateBack = {})
    }

    @Composable
    private fun Reminders() =
        ReminderSettingsContent(state = PlanningSampleData.reminders, actions = ReminderSettingsActions(), onNavigateBack = {})

    @Test
    fun reminders() = capture("reminders") { Reminders() }

    @Test
    fun remindersArabic() = captureArabic("reminders") { Reminders() }

    @Test
    fun remindersLargeText() = captureLargeText("reminders") { Reminders() }

    @Test
    fun remindersBlocked() = capture("reminders_blocked") {
        ReminderSettingsContent(PlanningSampleData.remindersBlocked, ReminderSettingsActions(), onNavigateBack = {})
    }

    @Test
    fun remindersRefused() = capture("reminders_refused") {
        ReminderSettingsContent(PlanningSampleData.remindersRefused, ReminderSettingsActions(), onNavigateBack = {})
    }

    @Composable
    private fun MonthStart() = MonthStartDialog(
        stored = 31,
        monthWith = { Periods(it, TimeZone.getTimeZone("UTC")).month(SampleData.NOW) },
        onChosen = {},
        onDismiss = {}
    )

    @Test
    fun monthStart() = capture("month_start") { MonthStart() }

    @Test
    fun monthStartArabic() = captureArabic("month_start") { MonthStart() }

    @Test
    fun monthStartLargeText() = captureLargeText("month_start") { MonthStart() }
}
