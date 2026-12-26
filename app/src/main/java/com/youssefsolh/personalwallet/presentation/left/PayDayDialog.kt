package com.youssefsolh.personalwallet.presentation.left

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.planning.DaysOfMonth
import com.youssefsolh.personalwallet.presentation.planning.SHORTEST_MONTH
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

private enum class Step { CHOICES, DAY_OF_MONTH, EVERY_WEEK, EVERY_TWO_WEEKS }

/** Chooses when pay day is. An answer that needs a day asks for it in a second dialog, and Back leads to the first. */
@Composable
fun PayDayDialog(overview: LeftOverview, onChosen: (PayDay) -> Unit, onDismiss: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.CHOICES) }
    val toChoices = { step = Step.CHOICES }
    val choose = { payDay: PayDay ->
        onChosen(payDay)
        onDismiss()
    }
    when (step) {
        Step.CHOICES -> ChoicesDialog(overview, onChosen = choose, onStep = { step = it }, onDismiss = onDismiss)

        Step.DAY_OF_MONTH -> PayDayOfMonthDialog(
            initial = (overview.payDay as? PayDay.DayOfMonth)?.day ?: overview.monthStartDay,
            onChosen = { choose(PayDay.DayOfMonth(it)) },
            onDismiss = toChoices
        )

        Step.EVERY_WEEK, Step.EVERY_TWO_WEEKS -> DayPickerDialog(
            initial = LocalDays.start(overview.left?.payDay?.day ?: overview.today),
            // The picker's value is midnight of the day in UTC, so the whole days in it are its number
            onPicked = { millis ->
                choose(PayDay.EveryWeeks(if (step == Step.EVERY_WEEK) 1 else 2, countedFrom = millis.floorDiv(LocalDays.DAY_MILLIS)))
            },
            onDismiss = toChoices
        )
    }
}

@Composable
private fun ChoicesDialog(overview: LeftOverview, onChosen: (PayDay) -> Unit, onStep: (Step) -> Unit, onDismiss: () -> Unit) {
    val selected = overview.payDay
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.left_ask_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                overview.incomes.forEach { income ->
                    val payDay = PayDay.Income(income.rule.id)
                    Choice(
                        title = income.name.asString(),
                        hint = stringResource(income.rule.frequency.labelRes()) + " · " + dayText(income.day, overview.today),
                        isSelected = selected == payDay,
                        onClick = { onChosen(payDay) }
                    )
                }
                if (overview.incomes.size > 1) {
                    Choice(
                        title = stringResource(R.string.left_pay_day_next_income),
                        hint = stringResource(R.string.left_pay_day_next_income_hint),
                        isSelected = selected == PayDay.NextIncome,
                        onClick = { onChosen(PayDay.NextIncome) }
                    )
                }
                Choice(
                    title = stringResource(R.string.left_pay_day_month_start),
                    hint = stringResource(R.string.month_start_day, overview.monthStartDay),
                    isSelected = selected == PayDay.MonthStart,
                    onClick = { onChosen(PayDay.MonthStart) }
                )
                Choice(
                    title = stringResource(R.string.left_pay_day_of_month),
                    hint = (selected as? PayDay.DayOfMonth)?.let { stringResource(R.string.month_start_day, it.day) },
                    isSelected = selected is PayDay.DayOfMonth,
                    onClick = { onStep(Step.DAY_OF_MONTH) }
                )
                for ((weeks, title, step) in WEEKS) {
                    val isSelected = selected is PayDay.EveryWeeks && selected.weeks == weeks
                    Choice(
                        title = stringResource(title),
                        hint = overview.left?.takeIf { isSelected }?.let { dayText(it.payDay.day, overview.today) }
                            ?: stringResource(R.string.left_pay_day_pick_next),
                        isSelected = isSelected,
                        onClick = { onStep(step) }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

private val WEEKS = listOf(
    Triple(1, R.string.frequency_weekly, Step.EVERY_WEEK),
    Triple(2, R.string.frequency_two_weeks, Step.EVERY_TWO_WEEKS)
)

@Composable
private fun Choice(title: String, hint: String?, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (hint != null) Text(text = hint, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun PayDayOfMonthDialog(initial: Int, onChosen: (Int) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableIntStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.left_pay_day_grid_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DaysOfMonth(chosen, onChosen = { chosen = it })
                if (chosen > SHORTEST_MONTH) Text(stringResource(R.string.month_start_short_months))
            }
        },
        confirmButton = { TextButton(onClick = { onChosen(chosen) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
