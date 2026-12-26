package com.youssefsolh.personalwallet.presentation.planning

import android.os.Build
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.presentation.alerts.LinkRow
import com.youssefsolh.personalwallet.presentation.alerts.planSummary
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import java.util.Date
import java.util.TimeZone

/** What the page about reminders can ask for. */
class ReminderSettingsActions(
    val onToggled: (kind: ReminderKind, isOn: Boolean) -> Unit = { _, _ -> },
    val onDaysBeforeSelected: (Int) -> Unit = {},
    val onMorningTimePicked: (minuteOfDay: Int) -> Unit = {},
    val onEveningTimePicked: (minuteOfDay: Int) -> Unit = {},
    /** To allow notifications: Android's question, or the phone's settings once it does not ask any more. */
    val onAllow: () -> Unit = {},
    val onOpenPhoneSettings: () -> Unit = {},
    val onOpenKindSettings: (ReminderKind) -> Unit = {},
    /** To the page about the bills of credit cards. */
    val onOpenCards: () -> Unit = {},
    val onSendTest: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun ReminderSettingsScreen(
    onNavigateBack: () -> Unit,
    onOpenCards: () -> Unit,
    viewModel: ReminderSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPhone() }

    // Kept over a rotation: Android's question is a window of its own
    var askedFor by rememberSaveable { mutableStateOf<ReminderKind?>(null) }
    val askPermission = rememberNotificationPermission { isAllowed -> viewModel.onPermissionAnswered(askedFor, isAllowed) }

    ReminderSettingsContent(
        state = state,
        actions = ReminderSettingsActions(
            onToggled = { kind, isOn ->
                if (isOn) {
                    askedFor = kind
                    askPermission()
                } else {
                    viewModel.setEnabled(kind, false)
                }
            },
            onDaysBeforeSelected = viewModel::setDaysBefore,
            onMorningTimePicked = viewModel::setMorningTime,
            onEveningTimePicked = viewModel::setEveningTime,
            onAllow = {
                askedFor = null
                // Before Android 13 there is no question, only the switch in the phone's settings
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) openNotificationSettings(context) else askPermission()
            },
            onOpenPhoneSettings = { openNotificationSettings(context) },
            onOpenKindSettings = { openNotificationSettings(context, it.channel) },
            onOpenCards = onOpenCards,
            onSendTest = viewModel::sendTest,
            onMessageShown = viewModel::clearMessage
        ),
        onNavigateBack = onNavigateBack
    )
}

private enum class ReminderDialog { DAYS_BEFORE, MORNING_TIME, EVENING_TIME }

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSettingsContent(state: ReminderSettingsUiState, actions: ReminderSettingsActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var dialog by rememberSaveable { mutableStateOf<ReminderDialog?>(null) }
    val settings = state.settings
    if (settings != null) GuideReady(GuidePlace.REMINDERS)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reminders_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (settings == null) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.isBlocked) BlockedCard(state.wasRefused, actions)
            Column(modifier = Modifier.guideTarget(GuideTarget.REMINDER_KINDS), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkRow(
                    title = stringResource(R.string.reminders_cards),
                    summary = planSummary(settings.card),
                    modifier = Modifier.guideTarget(GuideTarget.CARD_REMINDERS),
                    onClick = actions.onOpenCards
                )
                val billsMessage = if (state.hasCircles) R.string.reminders_bills_and_circles else R.string.reminders_bills_message
                KindSwitch(ReminderKind.BILLS, R.string.reminders_bills, billsMessage, state, actions)
                KindSwitch(ReminderKind.DEBTS, R.string.reminders_debts, R.string.reminders_debts_message, state, actions)
            }
            if (settings.bills || settings.debts) {
                ChoiceRow(R.string.reminders_before, daysBeforeText(settings.daysBefore)) { dialog = ReminderDialog.DAYS_BEFORE }
            }
            // Also while all of these are off: a card can have a plan of its own
            ChoiceRow(R.string.reminders_time, timeText(settings.morningTime)) { dialog = ReminderDialog.MORNING_TIME }
            HorizontalDivider()
            KindSwitch(ReminderKind.LOW_BALANCE, R.string.reminders_low_balance, R.string.reminders_low_balance_message, state, actions)
            KindSwitch(ReminderKind.RUNS_SHORT, R.string.short_title, R.string.reminders_short_message, state, actions)
            HorizontalDivider()
            KindSwitch(ReminderKind.ADDED, R.string.reminders_added, R.string.reminders_added_message, state, actions)
            HorizontalDivider()
            KindSwitch(ReminderKind.EVENING, R.string.reminders_evening, R.string.reminders_evening_message, state, actions)
            if (settings.evening) {
                ChoiceRow(R.string.reminders_time, timeText(settings.eveningTime)) { dialog = ReminderDialog.EVENING_TIME }
            }
            HorizontalDivider()
            if (state.isAppLockOn) Note(R.string.reminders_lock_note)
            Note(R.string.reminders_late_note)
            // There is nothing to hear or to see for whoever wants to be told only in the app
            if (settings.card.isOn && settings.card.kind != AlertKind.IN_APP) {
                OutlinedButton(onClick = actions.onSendTest, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.plan_test))
                }
            }
        }
    }

    if (settings != null) {
        val close = { dialog = null }
        when (dialog) {
            ReminderDialog.DAYS_BEFORE -> DaysBeforeDialog(settings.daysBefore, actions.onDaysBeforeSelected, close)
            ReminderDialog.MORNING_TIME -> TimeDialog(settings.morningTime, actions.onMorningTimePicked, close)
            ReminderDialog.EVENING_TIME -> TimeDialog(settings.eveningTime, actions.onEveningTimePicked, close)
            null -> Unit
        }
    }
}

/** Says that the phone holds back all notifications, and what can be done about it. */
@Composable
private fun BlockedCard(wasRefused: Boolean, actions: ReminderSettingsActions) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.symbol_notifications_off), contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Text(
                    text = stringResource(R.string.reminders_blocked_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Text(
                text = stringResource(if (wasRefused) R.string.reminders_refused_message else R.string.reminders_blocked_message),
                style = MaterialTheme.typography.bodyMedium
            )
            // After a refusal Android may not ask again, and before Android 13 it never does
            Button(
                onClick = if (wasRefused) actions.onOpenPhoneSettings else actions.onAllow,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(stringResource(if (wasRefused) R.string.reminders_open_settings else R.string.reminders_allow))
            }
        }
    }
}

@Composable
private fun KindSwitch(
    kind: ReminderKind,
    @StringRes title: Int,
    @StringRes message: Int,
    state: ReminderSettingsUiState,
    actions: ReminderSettingsActions
) {
    SwitchRow(
        title = stringResource(title),
        subtitle = stringResource(message),
        checked = state.settings?.isOn(kind) == true,
        onCheckedChange = { actions.onToggled(kind, it) }
    )
    if (kind in state.blockedKinds) {
        Text(
            text = stringResource(R.string.reminders_kind_blocked),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { actions.onOpenKindSettings(kind) }
                .heightIn(min = 48.dp)
                .padding(vertical = 4.dp)
        )
    }
}

/** A setting with its value, which opens a dialog. */
@Composable
private fun ChoiceRow(@StringRes title: Int, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = stringResource(title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(text = value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Note(@StringRes text: Int) = Text(
    text = stringResource(text),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

/** A time of the day as the phone writes it, "9:00 AM" or "09:00". */
@Composable
private fun timeText(minuteOfDay: Int): String {
    val format = DateFormat.getTimeFormat(LocalContext.current).apply { timeZone = TimeZone.getTimeZone("UTC") }
    return format.format(Date(minuteOfDay * 60_000L))
}

@Composable
private fun daysBeforeText(days: Int): String =
    if (days == 0) {
        stringResource(R.string.reminders_before_none)
    } else {
        pluralStringResource(R.plurals.reminders_before_days, days, days)
    }

@Composable
private fun DaysBeforeDialog(selected: Int, onSelected: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reminders_before)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                ReminderSettings.DAYS_BEFORE.forEach { days ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = days == selected, role = Role.RadioButton) {
                                onSelected(days)
                                onDismiss()
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = days == selected, onClick = null)
                        Text(text = daysBeforeText(days), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(selected: Int, onPicked: (minuteOfDay: Int) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(
        initialHour = selected / 60,
        initialMinute = selected % 60,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reminders_time)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                TimePicker(
                    state = picker,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    // Material takes amber for morning and afternoon, which here stands for what wants attention
                    colors = TimePickerDefaults.colors(
                        periodSelectorSelectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        periodSelectorSelectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onPicked(picker.hour * 60 + picker.minute)
                    onDismiss()
                }
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
