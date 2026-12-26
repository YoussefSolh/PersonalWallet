package com.youssefsolh.personalwallet.presentation.alerts

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.accounts.accountIcon
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.home.dayLabel
import com.youssefsolh.personalwallet.presentation.navigation.EditWalletRoute
import com.youssefsolh.personalwallet.presentation.planning.RemindersRoute
import com.youssefsolh.personalwallet.presentation.planning.openNotificationSettings
import com.youssefsolh.personalwallet.presentation.planning.rememberNotificationPermission
import com.youssefsolh.personalwallet.presentation.shortfall.UnknownState
import com.youssefsolh.personalwallet.presentation.shortfall.accountNotes
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountIcon
import com.youssefsolh.personalwallet.presentation.ui.icons.IconInShape
import com.youssefsolh.personalwallet.presentation.ui.icons.quietColors

/** What the page can ask for. */
class AlertsActions(
    val onOpen: (route: Any) -> Unit = {},
    val onClear: (List<Alert>) -> Unit = {},
    val onTomorrow: (Alert) -> Unit = {},
    val onAllow: () -> Unit = {}
)

/** With [putOffCards] the user came here with "Remind me tomorrow", from a notification that could not do it itself. */
@Composable
fun AlertsScreen(
    onNavigateBack: () -> Unit,
    onOpen: (route: Any) -> Unit,
    putOffCards: Boolean = false,
    viewModel: AlertsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    val askPermission = rememberNotificationPermission { viewModel.onShown() }
    // Who opens this page wants to hear of things, so this is the moment to ask, once
    LaunchedEffect(viewModel) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && viewModel.mayAsk()) askPermission()
    }
    LaunchedEffect(putOffCards) { if (putOffCards) viewModel.putOffCards() }
    LaunchedEffect(state.alerts, state.isLoading) { if (!state.isLoading) viewModel.onSeen(state.alerts) }
    AlertsContent(
        state = state,
        actions = AlertsActions(onOpen, viewModel::clear, viewModel::remindTomorrow, onAllow = { openNotificationSettings(context) }),
        onNavigateBack = onNavigateBack
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsContent(state: AlertsUiState, actions: AlertsActions, onNavigateBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.alerts_title)) },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (state.alerts.isNotEmpty()) {
                        IconButton(onClick = { actions.onClear(state.alerts) }) {
                            Icon(painterResource(R.drawable.symbol_done_all), contentDescription = stringResource(R.string.alerts_clear_all))
                        }
                    }
                    IconButton(onClick = { actions.onOpen(RemindersRoute) }) {
                        Icon(painterResource(R.drawable.symbol_tune), contentDescription = stringResource(R.string.alerts_settings))
                    }
                }
            )
        }
    ) { padding ->
        if (state.isLoading) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        PageList(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!state.isAllowed) item(key = "blocked") { NotAllowedCard(actions.onAllow) }
            if (state.hasFailed) item(key = "failed") { QuietText(stringResource(R.string.alerts_failed)) }
            state.alerts.groupBy { it.day }.forEach { (day, alerts) ->
                item(key = "day-$day") {
                    SectionHeading(dayLabel(LocalDays.start(day), state.today), Modifier.padding(top = 12.dp))
                }
                items(alerts, key = { it.key }) { alert ->
                    AlertCard(alert, isNew = alert.isNew || alert.key in state.newHere, today = state.today, actions = actions)
                }
            }
            if (state.alerts.isEmpty() && !state.hasFailed) {
                item(key = "none") {
                    val notes = state.outlook?.let { accountNotes(it) }.orEmpty()
                    if (state.outlook?.isUnknown == true) {
                        UnknownState(actions.onOpen)
                    } else {
                        EmptyState(
                            icon = R.drawable.symbol_notifications,
                            title = if (notes.isEmpty()) stringResource(R.string.alerts_none_title) else notes.joinToString("\n"),
                            message = stringResource(R.string.alerts_none_message)
                        )
                    }
                }
            }
            if (state.cardsWithoutDays.isNotEmpty()) {
                item(key = "without-days") { WithoutDays(state, actions) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertCard(alert: Alert, isNew: Boolean, today: Long, actions: AlertsActions) {
    val title = alert.title.asString()
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) { actions.onOpen(alert.destination) }
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AlertPicture(alert)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (isNew) {
                        Text(
                            text = stringResource(R.string.alerts_new),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(text = title, style = MaterialTheme.typography.titleSmall)
                    alert.lines(today).forEach { QuietText(it.asString()) }
                }
            }
            IconButton(onClick = { actions.onClear(listOf(alert)) }) {
                Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_alert_clear, title))
            }
        }
        val subject = alert.subject
        if (subject is Alert.Subject.CardBill) {
            FlowRow(modifier = Modifier.padding(start = 52.dp, end = 8.dp, bottom = 4.dp)) {
                TextButton(onClick = { actions.onOpen(paymentOf(subject.bill)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.alerts_already_paid))
                }
                TextButton(onClick = { actions.onTomorrow(alert) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.alerts_tomorrow))
                }
            }
        }
    }
}

/** An account looks as it does everywhere, and the rest is quiet. */
@Composable
private fun AlertPicture(alert: Alert) = when (val subject = alert.subject) {
    is Alert.Subject.CardBill -> AccountAvatar(AccountIcon.CREDIT_CARD, size = 36.dp)
    is Alert.Subject.CardExpiry -> AccountAvatar(AccountIcon.DEBIT_CARD, size = 36.dp)
    is Alert.Subject.Interest -> AccountAvatar(subject.account.accountIcon, size = 36.dp)
    is Alert.Subject.LowBalance -> AccountAvatar(subject.account.accountIcon, size = 36.dp)
    is Alert.Subject.RunsShort -> IconInShape(R.drawable.symbol_account_balance_wallet, quietColors, size = 36.dp)
    is Alert.Subject.Trial -> IconInShape(R.drawable.symbol_event_repeat, quietColors, size = 36.dp)
    is Alert.Subject.Bill -> IconInShape(R.drawable.symbol_event_repeat, quietColors, size = 36.dp)
    is Alert.Subject.Circle -> IconInShape(R.drawable.symbol_autorenew, quietColors, size = 36.dp)
    is Alert.Subject.Debt -> IconInShape(R.drawable.symbol_handshake, quietColors, size = 36.dp)
    is Alert.Subject.Budget -> IconInShape(R.drawable.symbol_pie_chart, quietColors, size = 36.dp)
    is Alert.Subject.Backup -> IconInShape(R.drawable.symbol_backup, quietColors, size = 36.dp)
}

private fun paymentOf(bill: Reminder.CardBill) = PayCardRoute(bill.card.id, bill.closingDay)

/** An empty list must not look as if no bill were due, when the app only does not know the day. */
@Composable
private fun WithoutDays(state: AlertsUiState, actions: AlertsActions) {
    val cards = state.cardsWithoutDays
    Column(modifier = Modifier.padding(top = 12.dp)) {
        QuietText(stringResource(R.string.alerts_without_days, formatList(cards.map { it.name })))
        cards.forEach { card ->
            TextButton(onClick = { actions.onOpen(EditWalletRoute(card.id)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.alerts_enter_days, card.name))
            }
        }
    }
}

/** Says that the phone holds back all notifications, so that nobody waits for one. */
@Composable
internal fun NotAllowedCard(onAllow: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.symbol_notifications_off), contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Text(stringResource(R.string.alerts_not_allowed), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onAllow, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.reminders_allow)) }
        }
    }
}

@Composable
internal fun QuietText(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** How many notifications there are, for Home. */
data class AlertCount(val all: Int = 0, val new: Int = 0)

@Composable
fun rememberAlertCount(viewModel: AlertsViewModel = hiltViewModel()): AlertCount {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown(isUrgent = false) }
    return AlertCount(state.alerts.size, state.newCount)
}

/** The way to the list, with the number of new ones. */
@Composable
fun AlertBell(newCount: Int, onClick: () -> Unit) {
    val label = if (newCount == 0) {
        stringResource(R.string.alerts_title)
    } else {
        pluralStringResource(R.plurals.cd_alerts_new, newCount, newCount)
    }
    IconButton(onClick = onClick) {
        BadgedBox(
            badge = {
                if (newCount > 0) {
                    Badge(modifier = Modifier.clearAndSetSemantics { }) {
                        // As large as the icon it stands on: larger text would be cut off. The number is in the label as well
                        val size = with(LocalDensity.current) { 11.dp.toSp() }
                        Text(formatCount(newCount), fontSize = size, lineHeight = size)
                    }
                }
            }
        ) {
            Icon(painterResource(R.drawable.symbol_notifications), contentDescription = label)
        }
    }
}
