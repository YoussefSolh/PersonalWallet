package com.youssefsolh.personalwallet.presentation.alerts

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.NewBill
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.planning.openNotificationSettings
import com.youssefsolh.personalwallet.presentation.planning.rememberNotificationPermission
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle

/** What the page can ask for. */
class CardPlanActions(
    val onChanged: ((CardReminderPlan) -> CardReminderPlan) -> Unit = {},
    val onOwnChanged: (Boolean) -> Unit = {},
    val onOpen: (route: Any) -> Unit = {},
    val onAllow: () -> Unit = {},
    val onOpenGroup: (ReminderKind) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun CardPlanScreen(
    cardId: String?,
    onNavigateBack: () -> Unit,
    onOpen: (route: Any) -> Unit,
    viewModel: CardPlanViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(cardId) { viewModel.start(cardId) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPhone() }
    // Without the permission the choice stays: the reminders are in the app all the same
    val askPermission = rememberNotificationPermission { viewModel.checkPhone() }
    CardPlanContent(
        state = state,
        actions = CardPlanActions(
            onChanged = { change ->
                viewModel.change(change)
                val before = state.plan
                val after = before?.let(change)
                val isWanted = after != null && after.isOn && after.kind != AlertKind.IN_APP
                if (isWanted && (!before.isOn || before.kind == AlertKind.IN_APP)) askPermission()
            },
            onOwnChanged = viewModel::setOwn,
            onOpen = onOpen,
            onAllow = { openNotificationSettings(context) },
            onOpenGroup = { openNotificationSettings(context, it.channel) },
            onMessageShown = viewModel::clearMessage
        ),
        onNavigateBack = onNavigateBack
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardPlanContent(state: CardPlanUiState, actions: CardPlanActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    if (state.plan != null) GuideReady(GuidePlace.CARD_PLAN)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.card?.name ?: stringResource(R.string.reminders_cards)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val plan = state.plan
        if (plan == null) {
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
            if (state.isNotified && !state.isAllowed) NotAllowedCard(actions.onAllow)
            if (state.isNotified) state.silenced?.let { SilencedNote(it, actions.onOpenGroup) }
            if (state.card != null) {
                Column(modifier = Modifier.selectableGroup()) {
                    Choice(stringResource(R.string.plan_like_all), planSummary(plan).takeIf { !state.isOwn }, !state.isOwn) { actions.onOwnChanged(false) }
                    Choice(stringResource(R.string.plan_own), null, state.isOwn) { if (!state.isOwn) actions.onOwnChanged(true) }
                }
                HorizontalDivider()
            }
            if (state.card == null || state.isOwn) {
                Plan(plan, actions.onChanged)
            }
            if (state.card == null && state.cardsWithOwn.isNotEmpty()) {
                HorizontalDivider()
                SectionHeading(stringResource(R.string.plan_cards_with_own))
                state.cardsWithOwn.forEach { (card, own) ->
                    LinkRow(card.name, planSummary(own)) { actions.onOpen(CardPlanRoute(card.id)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Plan(plan: CardReminderPlan, onChanged: ((CardReminderPlan) -> CardReminderPlan) -> Unit) {
    SwitchRow(
        title = stringResource(R.string.plan_on),
        subtitle = stringResource(R.string.plan_on_message),
        checked = plan.isOn,
        onCheckedChange = { isOn -> onChanged { it.copy(isOn = isOn) } }
    )
    if (!plan.isOn) return

    Column(modifier = Modifier.guideTarget(GuideTarget.PLAN_WHEN), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(stringResource(R.string.plan_when), Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardReminderPlan.DAYS_BEFORE.forEach { days ->
                val isChosen = days in plan.daysBefore
                FilterChip(
                    selected = isChosen,
                    onClick = { onChanged { it.copy(daysBefore = if (days in it.daysBefore) it.daysBefore - days else it.daysBefore + days) } },
                    label = { Text(daysText(days)) },
                    leadingIcon = if (isChosen) {
                        { Icon(painterResource(R.drawable.symbol_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    }
                )
            }
        }
    }
    SwitchRow(
        title = stringResource(R.string.plan_daily),
        subtitle = stringResource(R.string.plan_daily_message),
        checked = plan.untilPaid,
        onCheckedChange = { isOn -> onChanged { it.copy(untilPaid = isOn) } }
    )

    SectionHeading(stringResource(R.string.plan_new_bill), Modifier.padding(top = 8.dp))
    Column(modifier = Modifier.selectableGroup()) {
        NewBill.entries.forEach { choice ->
            Choice(stringResource(choice.label), null, choice == plan.newBill) { onChanged { it.copy(newBill = choice) } }
        }
    }

    Column(modifier = Modifier.guideTarget(GuideTarget.PLAN_HOW), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(stringResource(R.string.plan_how), Modifier.padding(top = 8.dp))
        Column(modifier = Modifier.selectableGroup()) {
            AlertKind.entries.forEach { kind ->
                Choice(stringResource(kind.label), stringResource(kind.explanation), kind == plan.kind) { onChanged { it.copy(kind = kind) } }
            }
        }
    }
}

@get:StringRes
private val NewBill.label: Int
    get() = when (this) {
        NewBill.NOTHING -> R.string.plan_new_bill_nothing
        NewBill.IN_APP -> R.string.plan_new_bill_in_app
        NewBill.NOTIFY -> R.string.plan_new_bill_notify
    }

@get:StringRes
private val AlertKind.label: Int
    get() = when (this) {
        AlertKind.IN_APP -> R.string.plan_in_app
        AlertKind.QUIET -> R.string.plan_quiet
        AlertKind.NORMAL -> R.string.plan_normal
        AlertKind.URGENT -> R.string.plan_urgent
    }

@get:StringRes
private val AlertKind.explanation: Int
    get() = when (this) {
        AlertKind.IN_APP -> R.string.plan_in_app_message
        AlertKind.QUIET -> R.string.plan_quiet_message
        AlertKind.NORMAL -> R.string.plan_normal_message
        AlertKind.URGENT -> R.string.plan_urgent_message
    }

/** One of several choices, with a sentence about it if need be. */
@Composable
private fun Choice(title: String, message: String?, isChosen: Boolean, onChosen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = isChosen, role = Role.RadioButton, onClick = onChosen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = isChosen, onClick = null)
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            message?.let { QuietText(it) }
        }
    }
}

/** A line that leads to a page of its own. */
@Composable
internal fun LinkRow(title: String, summary: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            QuietText(summary)
        }
        Icon(painterResource(R.drawable.symbol_keyboard_arrow_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Says that this group of notifications is turned off in the phone's settings, and opens them. */
@Composable
private fun SilencedNote(group: ReminderKind, onOpenGroup: (ReminderKind) -> Unit) = Text(
    text = stringResource(R.string.reminders_kind_blocked),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.error,
    modifier = Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button) { onOpenGroup(group) }
        .heightIn(min = 48.dp)
        .padding(vertical = 4.dp)
)

@Composable
private fun daysText(days: Int): String =
    if (days == 0) stringResource(R.string.plan_on_the_day) else pluralStringResource(R.plurals.reminders_before_days, days, days)

/** A plan in one line, such as "3 days before · On the due day · Normal". */
@Composable
internal fun planSummary(plan: CardReminderPlan): String {
    if (!plan.isOn) return stringResource(R.string.plan_off)
    val days = CardReminderPlan.DAYS_BEFORE.filter { it in plan.daysBefore }.map { daysText(it) }
    val kind = stringResource(plan.kind.label)
    return (days + kind).joinToString(" · ")
}

/** On the page of a card: when its bills are mentioned, and whether anything can reach the user at all. */
@Composable
fun CardRemindersLine(cardId: String, onOpen: (route: Any) -> Unit, viewModel: CardPlanViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(cardId) { viewModel.start(cardId) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPhone() }
    CardRemindersLineContent(state, onOpen) { openNotificationSettings(context) }
}

@Composable
fun CardRemindersLineContent(state: CardPlanUiState, onOpen: (route: Any) -> Unit, onAllow: () -> Unit) {
    val plan = state.plan ?: return
    val card = state.card ?: return
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        LinkRow(stringResource(R.string.reminders_title), planSummary(plan)) { onOpen(CardPlanRoute(card.id)) }
        // Without a due day there is nothing yet that could not be delivered
        if (state.isNotified && card.dueDay != null && !state.isAllowed) NotAllowedCard(onAllow)
        if (state.isNotified && card.dueDay != null) state.silenced?.let { SilencedNote(it) { onAllow() } }
    }
}
