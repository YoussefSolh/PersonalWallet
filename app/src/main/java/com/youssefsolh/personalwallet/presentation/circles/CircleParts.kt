package com.youssefsolh.personalwallet.presentation.circles

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.SwapTarget
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.planning.LabelsAndAmount
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormDialog
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

@Composable
private fun Line(isFirst: Boolean, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    if (!isFirst) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

/** One turn, with who has it. With [onClick] it can be changed. */
@Composable
internal fun TurnLine(book: CircleBook, member: CircleMember, isFirst: Boolean, onClick: (() -> Unit)?) = Line(isFirst, onClick) {
    val place = member.place
    Column(modifier = Modifier.weight(1f)) {
        Text(member.label.asString(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            text = if (place == null) stringResource(R.string.circle_turn_open) else turnName(place, book.dayOf(place)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (onClick != null) Icon(painterResource(R.drawable.symbol_swap_horiz), contentDescription = stringResource(R.string.circle_change_turn))
}

@Composable
private fun turnName(place: Int, day: Long): String = stringResource(R.string.circle_turn_on, formatCount(place), dayText(day))

/** One payment of the user. A tap takes it back. */
@Composable
internal fun HistoryLine(payment: CirclePayment, unit: MoneyUnit, isFirst: Boolean, onClick: () -> Unit) = Line(isFirst, onClick) {
    val isPot = payment.direction == CirclePaymentDirection.GOT_POT
    LabelsAndAmount(amount = { Text(formatMoney(payment.amount, unit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }) {
        Text(stringResource(if (isPot) R.string.circle_history_got else R.string.circle_history_paid), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = stringResource(R.string.circle_round_short, formatCount(payment.round)) + " · " + dayText(payment.day),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The list of an organiser for one round: who gets the money, who has paid and who has not. */
@Composable
internal fun RoundList(book: CircleBook, state: CircleUiState, actions: CircleActions) {
    val round = state.shownRound ?: 1
    var correcting by rememberSaveable { mutableStateOf<String?>(null) }
    var isSharing by rememberSaveable { mutableStateOf(false) }
    val open = book.unpaid(round)
    val isEnabled = !state.isBusy && !book.isClosed

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        SectionHeading(stringResource(R.string.circle_list_title))
        Text(
            text = stringResource(R.string.circle_list_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.onRoundShown(round - 1) }, enabled = round > 1) {
                Icon(painterResource(R.drawable.symbol_keyboard_arrow_left), contentDescription = stringResource(R.string.cd_circle_round_before))
            }
            Text(
                text = turnName(round, book.dayOf(round)),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { actions.onRoundShown(round + 1) }, enabled = round < book.circle.rounds) {
                Icon(painterResource(R.drawable.symbol_keyboard_arrow_right), contentDescription = stringResource(R.string.cd_circle_round_after))
            }
        }
        PotCard(book, round, state, isEnabled, actions)
        Card(modifier = Modifier.fillMaxWidth()) {
            // First who has not paid
            (open + (book.members - open.toSet())).forEachIndexed { index, member ->
                PaidLine(book, member, round, state.unit, isFirst = index == 0, isEnabled, onPaid = { actions.onMarkPaid(setOf(member.id)) }, onCorrect = { correcting = member.id })
            }
        }
        val others = open.filterNot { it.isMe }
        if (others.size > 1) {
            TextButton(onClick = { actions.onMarkPaid(others.mapTo(HashSet()) { it.id }) }, enabled = isEnabled) {
                Text(stringResource(R.string.circle_all_others_paid))
            }
        }
        QuietButton(onClick = { isSharing = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.circle_send_list))
        }
    }

    val payments = book.payments.filter { it.memberId == correcting && it.round == round && it.direction == CirclePaymentDirection.PAID_IN }
    if (payments.isNotEmpty()) CorrectDialog(payments, actions, onClose = { correcting = null })
    if (isSharing) MessageDialog(book, round, state.unit, onClose = { isSharing = false })
}

/** Who gets the money of this round, and whether they have it. */
@Composable
private fun PotCard(book: CircleBook, round: Int, state: CircleUiState, isEnabled: Boolean, actions: CircleActions) {
    val turn = book.membersAt(round)
    val names = UiText.Listed(turn.map { it.label }).asString()
    val waiting = turn.filter { !it.isMe && book.potLeft(it).signum() > 0 }
    val handed = book.payments.filter { payment -> payment.direction == CirclePaymentDirection.GOT_POT && turn.any { it.id == payment.memberId } }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (turn.isEmpty()) stringResource(R.string.circle_gets_nobody) else stringResource(R.string.circle_gets, names),
                style = MaterialTheme.typography.bodyLarge
            )
            if (turn.isNotEmpty()) {
                val pot = turn.map(book::potOf).reduce { sum, part -> sum + part }
                Text(formatMoney(pot, state.unit), style = MaterialTheme.typography.titleMedium)
            }
            if (waiting.isNotEmpty()) {
                TextButton(onClick = { actions.onHandOver(waiting.mapTo(HashSet()) { it.id }) }, enabled = isEnabled) {
                    Text(stringResource(R.string.circle_hand_over))
                }
            } else if (handed.isNotEmpty()) {
                Text(stringResource(R.string.circle_handed_over, dayText(handed.maxOf { it.day })), color = MaterialTheme.colorScheme.onSurfaceVariant)
                // The user's own money is taken back in the history, where its wallet is considered
                val others = handed.filter { it.transactionId == null }
                if (others.size == handed.size) {
                    TextButton(onClick = { actions.onTakeBack(others.mapTo(HashSet()) { it.id }) }, enabled = isEnabled) {
                        Text(stringResource(R.string.circle_take_back))
                    }
                }
            }
        }
    }
}

@Composable
private fun PaidLine(
    book: CircleBook,
    member: CircleMember,
    round: Int,
    unit: MoneyUnit,
    isFirst: Boolean,
    isEnabled: Boolean,
    onPaid: () -> Unit,
    onCorrect: () -> Unit
) {
    val missing = book.missing(member, round)
    val payment = book.payments.lastOrNull { it.memberId == member.id && it.round == round && it.direction == CirclePaymentDirection.PAID_IN }
    val isPaid = missing.signum() == 0
    Line(isFirst, onClick = onCorrect.takeIf { isPaid && isEnabled && payment?.transactionId == null }) {
        Icon(
            painter = painterResource(if (isPaid) R.drawable.symbol_check_circle else R.drawable.symbol_schedule),
            contentDescription = null,
            tint = if (isPaid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        val name = member.label.asString()
        val mark = stringResource(R.string.cd_circle_mark_paid, name)
        LabelsAndAmount(
            amount = {
                // The user's own payment has a button above, which asks for the wallet
                if (!isPaid && !member.isMe) {
                    TextButton(onClick = onPaid, enabled = isEnabled, modifier = Modifier.semantics { contentDescription = mark }) {
                        Text(stringResource(R.string.circle_has_paid))
                    }
                }
            }
        ) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = if (isPaid && payment != null) {
                    listOfNotNull(uiText(R.string.circle_paid_on, dayText(payment.day)), payment.method?.let { uiText(it.labelRes) })
                        .map { it.asString() }.joinToString(" · ")
                } else {
                    stringResource(R.string.circle_not_paid, formatMoney(missing, unit))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** When and how somebody has paid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CorrectDialog(payments: List<CirclePayment>, actions: CircleActions, onClose: () -> Unit) {
    val last = payments.last()
    val ids = payments.mapTo(HashSet()) { it.id }
    var day by rememberSaveable { mutableLongStateOf(last.day) }
    var method by rememberSaveable { mutableStateOf(last.method) }
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    if (isChoosing) {
        DayPickerDialog(LocalDays.start(day), onPicked = { day = it / LocalDays.DAY_MILLIS }, onDismiss = { isChoosing = false })
        return
    }
    FormDialog(
        title = stringResource(R.string.circle_correct_title),
        hasChanges = day != last.day || method != last.method,
        isBusy = false,
        onSave = {
            actions.onCorrect(ids, day, method)
            onClose()
        },
        onClose = onClose
    ) {
        PickerField(
            label = stringResource(R.string.transaction_date_label),
            value = dayText(day),
            placeholder = "",
            onClick = { isChoosing = true },
            // Large text would lose the top of the label
            modifier = Modifier.padding(top = 8.dp),
            trailingIcon = R.drawable.symbol_calendar_today
        )
        FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf<CirclePaymentMethod?>(null) + CirclePaymentMethod.entries).forEach { choice ->
                ChoiceChip(
                    selected = method == choice,
                    onClick = { method = choice },
                    label = stringResource(choice?.labelRes ?: R.string.circle_method_none)
                )
            }
        }
        TextButton(
            onClick = {
                actions.onTakeBack(ids)
                onClose()
            }
        ) { Text(stringResource(R.string.circle_take_back)) }
    }
}

/** Chooses another turn, and says with whom it is exchanged. */
@Composable
internal fun MoveDialog(book: CircleBook, member: CircleMember, today: Long, onMove: (SwapTarget) -> Unit, onDismiss: () -> Unit) {
    val targets = remember(book, member, today) { book.swapTargets(member, today) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.circle_change_title, member.label.asString())) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                targets.forEach { target ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onMove(target) }
                            .heightIn(min = 48.dp)
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(turnName(target.place, book.dayOf(target.place)), style = MaterialTheme.typography.bodyLarge)
                        if (target.others.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.circle_exchange_with, UiText.Listed(target.others.map { it.label }).asString()),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** The message for the group exactly as it will be sent. */
@Composable
internal fun MessageDialog(book: CircleBook, round: Int, unit: MoneyUnit, onClose: () -> Unit) {
    val context = LocalContext.current
    val text = remember(book, round, unit, context, LocalConfiguration.current) { book.message(round, unit, context) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.circle_send_list)) },
        text = { SelectionContainer(Modifier.verticalScroll(rememberScrollState())) { Text(text) } },
        confirmButton = {
            TextButton(
                onClick = {
                    onClose()
                    context.send(text, book.circle.name)
                }
            ) { Text(stringResource(R.string.statement_share)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** Leaves the choice of the app to the user. [title] is the subject when that is a mail app. */
private fun Context.send(text: String, title: String) {
    val request = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, title)
    leaving { startActivity(Intent.createChooser(request, title)) }
}
