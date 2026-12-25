package com.youssefsolh.personalwallet.presentation.times

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState

/**
 * How many times a recurring transaction runs, for whoever thinks in instalments and not in a last
 * day. The field for that day is above it, and takes the other's place when it is filled in.
 */
@Composable
fun TimesField(state: EditRecurringUiState, onTimesChanged: (String) -> Unit) = NumberField(
    value = state.times,
    onValueChange = onTimesChanged,
    label = stringResource(R.string.times_label),
    decimals = 0,
    error = state.timesError,
    hint = timesHint(state),
    imeAction = ImeAction.Done
)

/** What the number means: the sum of all, or the number itself while a last day is chosen. */
@Composable
private fun timesHint(state: EditRecurringUiState): String? {
    val times = state.timesInAll ?: return null
    if (state.endDate != null) return pluralStringResource(R.plurals.times_until_then, times, times)
    val toCome = state.parsedAmount?.let { it * (times - state.done).toBigDecimal() } ?: return null
    // It comes of the amount in the form, which can be seen as well
    val sum = formatOpenly(toCome, state.wallet?.unit ?: MoneyUnit(symbol = ""))
    return if (state.done == 0) stringResource(R.string.times_sum, sum) else stringResource(R.string.times_done_and_to_come, state.done, sum)
}

/** Such as "3 of 12 done" and "$900.00 left to pay". Nothing for a rule without an end, or one that has ended. */
@Composable
fun timesLines(rule: RecurringTransaction, unit: MoneyUnit?): List<String> {
    val times = rule.times?.takeIf { !rule.hasEnded } ?: return emptyList()
    val toCome = formatMoney(rule.amountToCome ?: return emptyList(), unit ?: MoneyUnit(symbol = ""))
    return listOf(
        stringResource(R.string.times_progress, rule.nextIndex, times),
        stringResource(if (rule.type == TransactionType.EXPENSE) R.string.times_to_pay else R.string.times_to_come, toCome)
    )
}
