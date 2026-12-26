package com.youssefsolh.personalwallet.presentation.subscriptions

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate

/** The part about subscriptions in the form of a recurring expense. The free trial is only asked for once it is one. */
@Composable
fun SubscriptionFields(
    isSubscription: Boolean,
    /** The number of the last day that costs nothing. */
    trialEndsOn: Long?,
    nextDate: Long,
    onSubscriptionChanged: (Boolean) -> Unit,
    onTrialPicked: (pickerMillis: Long?) -> Unit
) {
    var choosingTrial by rememberSaveable { mutableStateOf(false) }
    SwitchRow(
        title = stringResource(R.string.subs_yes),
        subtitle = stringResource(R.string.subs_switch_message),
        checked = isSubscription,
        onCheckedChange = onSubscriptionChanged
    )
    if (!isSubscription) return
    PickerField(
        label = stringResource(R.string.subs_trial_label),
        value = trialEndsOn?.let { formatDate(LocalDays.start(it)) },
        placeholder = stringResource(R.string.subs_trial_none),
        onClick = { choosingTrial = true },
        trailingIcon = R.drawable.symbol_calendar_today
    )
    if (trialEndsOn != null) {
        TextButton(onClick = { onTrialPicked(null) }) { Text(stringResource(R.string.subs_trial_remove)) }
    }
    if (choosingTrial) {
        DayPickerDialog(
            initial = trialEndsOn?.let { LocalDays.start(it) } ?: nextDate,
            onPicked = { onTrialPicked(it) },
            onDismiss = { choosingTrial = false }
        )
    }
}
