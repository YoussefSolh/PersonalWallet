package com.youssefsolh.personalwallet.presentation.circles

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.CirclePlan
import com.youssefsolh.personalwallet.domain.circles.SwapTarget
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu
import java.math.BigDecimal

/** Where the page of a circle leads. */
class CircleNavigation(
    val onBack: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onMoney: (CircleMoney, round: Int) -> Unit = { _, _ -> }
)

/** What the page of a circle can ask for, beyond going to another screen. */
class CircleActions(
    val onRoundShown: (Int) -> Unit = {},
    val onMarkPaid: (members: Set<String>) -> Unit = {},
    val onHandOver: (members: Set<String>) -> Unit = {},
    val onCorrect: (payments: Set<String>, day: Long, method: CirclePaymentMethod?) -> Unit = { _, _, _ -> },
    val onTakeBack: (payments: Set<String>) -> Unit = {},
    val onMove: (CircleMember, SwapTarget) -> Unit = { _, _ -> },
    val onStop: () -> Unit = {},
    val onGoOn: () -> Unit = {},
    val onSettle: () -> Unit = {},
    val onUnsettle: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun CircleScreen(circleId: String, navigation: CircleNavigation, viewModel: CircleViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh(circleId) }
    GoOnWhenSaved(state.isDeleted, navigation.onBack)
    val actions = remember(viewModel) {
        CircleActions(
            onRoundShown = viewModel::onRoundShown,
            onMarkPaid = viewModel::markPaid,
            onHandOver = viewModel::handOver,
            onCorrect = viewModel::correct,
            onTakeBack = viewModel::takeBack,
            onMove = viewModel::move,
            onStop = viewModel::stop,
            onGoOn = viewModel::goOn,
            onSettle = viewModel::settle,
            onUnsettle = viewModel::unsettle,
            onDelete = viewModel::delete,
            onRetry = { viewModel.refresh(circleId) },
            onMessageShown = viewModel::clearMessage
        )
    }
    CircleContent(state, actions, navigation)
}

/** The questions that can stand in front of the page. */
private enum class Asking { STOP, SETTLE, DELETE }

/** One circle, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircleContent(state: CircleUiState, actions: CircleActions, navigation: CircleNavigation) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    var movingId by rememberSaveable { mutableStateOf<String?>(null) }
    var takingBackId by rememberSaveable { mutableStateOf<String?>(null) }
    val book = state.book

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(book?.circle?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(navigation.onBack) },
                actions = {
                    if (book != null && state.loadError == null) {
                        CircleMenu(book, navigation.onEdit, onGoOn = actions.onGoOn, onAsk = { asking = it })
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), Modifier.padding(padding), actions.onRetry)

            book == null -> LoadingState(Modifier.padding(padding))

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "stand") { StandCard(book, state) }
                if (book.isClosed) {
                    item(key = "open") { OpenButtons(book, enabled = !state.isBusy, actions, navigation, onSettle = { asking = Asking.SETTLE }) }
                } else {
                    ownMoney(book, state, navigation)
                }
                if (book.circle.isOrganiser) item(key = "list") { RoundList(book, state, actions) }
                turns(book, state, onMove = { movingId = it.id })
                history(book, state.unit, onTakeBack = { takingBackId = it.id })
            }
        }
    }

    if (book == null) return
    when (asking) {
        Asking.STOP -> ConfirmDialog(
            title = stringResource(R.string.circle_stop_title),
            message = stringResource(R.string.circle_stop_message),
            confirmLabel = stringResource(R.string.circle_stop_confirm),
            onConfirm = {
                asking = null
                actions.onStop()
            },
            onDismiss = { asking = null }
        )
        Asking.SETTLE -> ConfirmDialog(
            title = stringResource(R.string.circle_settle),
            message = stringResource(
                if (book.worth.signum() > 0) R.string.circle_settle_back else R.string.circle_settle_owed,
                formatMoney(book.worth.abs(), state.unit)
            ),
            confirmLabel = stringResource(R.string.circle_settle_confirm),
            onConfirm = {
                asking = null
                actions.onSettle()
            },
            onDismiss = { asking = null }
        )
        Asking.DELETE -> ConfirmDialog(
            title = stringResource(R.string.circle_delete_title),
            message = stringResource(R.string.circle_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                asking = null
                actions.onDelete()
            },
            onDismiss = { asking = null }
        )
        null -> Unit
    }
    book.members.firstOrNull { it.id == movingId }?.let { member ->
        MoveDialog(book, member, state.today, onMove = {
            movingId = null
            actions.onMove(member, it)
        }, onDismiss = { movingId = null })
    }
    book.payments.firstOrNull { it.id == takingBackId }?.let { payment ->
        ConfirmDialog(
            title = stringResource(R.string.circle_take_back_title),
            message = stringResource(if (payment.transactionId == null) R.string.circle_take_back_message else R.string.circle_take_back_wallet),
            confirmLabel = stringResource(R.string.circle_take_back),
            onConfirm = {
                takingBackId = null
                actions.onTakeBack(setOf(payment.id))
            },
            onDismiss = { takingBackId = null }
        )
    }
}

@Composable
private fun CircleMenu(book: CircleBook, onEdit: () -> Unit, onGoOn: () -> Unit, onAsk: (Asking) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun Item(text: String, @DrawableRes icon: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = {
            isOpen = false
            onClick()
        }
    )

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.symbol_more_vert), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (book.isClosed) {
                Item(stringResource(R.string.circle_go_on), R.drawable.symbol_refresh, onGoOn)
            } else {
                Item(stringResource(R.string.circle_edit), R.drawable.symbol_edit, onEdit)
                if (!book.isOver) Item(stringResource(R.string.circle_stop), R.drawable.symbol_close) { onAsk(Asking.STOP) }
            }
            Item(stringResource(R.string.circle_delete), R.drawable.symbol_delete) { onAsk(Asking.DELETE) }
        }
    }
}

/** How the circle stands, for the user before all. */
@Composable
private fun StandCard(book: CircleBook, state: CircleUiState) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) { },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(book.standText(state.today).asString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = stringResource(R.string.circle_each, formatMoney(book.circle.contribution, state.unit)) +
                    " · " + stringResource(book.circle.frequency.labelRes()),
                color = quiet
            )
            book.turnText()?.let { Text(it.asString()) }
            val pot = book.mine.filter { book.potLeft(it).signum() > 0 }.fold(BigDecimal.ZERO) { sum, share -> sum + book.potLeft(share) }
            if (!book.isClosed && pot.signum() > 0) Text(stringResource(R.string.circle_you_get, formatMoney(pot, state.unit)))
            book.worthText(state.unit)?.let { Text(it.asString()) }
            if (book.circle.note.isNotBlank()) Text(book.circle.note, style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
    }
}

/** After the group has stopped: what is open can be paid, or given up. */
@Composable
private fun OpenButtons(book: CircleBook, enabled: Boolean, actions: CircleActions, navigation: CircleNavigation, onSettle: () -> Unit) {
    val size = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (book.worth.signum() != 0) {
            Button(onClick = { navigation.onMoney(CircleMoney.OPEN, 1) }, enabled = enabled, modifier = size) {
                Text(stringResource(if (book.worth.signum() > 0) R.string.circle_got else R.string.circle_paid))
            }
            QuietButton(onClick = onSettle, enabled = enabled, modifier = size) { Text(stringResource(R.string.circle_settle)) }
        }
        if (book.circle.settledDay != null) {
            QuietButton(onClick = actions.onUnsettle, enabled = enabled, modifier = size) { Text(stringResource(R.string.circle_unsettle)) }
        }
    }
}

/** Whoever pays or gets the money some days early can say so. */
private const val DAYS_EARLY = 7

/** What is due for the user, and what comes next. */
private fun LazyListScope.ownMoney(book: CircleBook, state: CircleUiState, navigation: CircleNavigation) {
    val planned = book.planned(until = book.lastDay)
    val (pots, payments) = planned.partition { it.direction == CirclePaymentDirection.GOT_POT }
    val due = payments.filter { it.day <= state.today }
    val shown = (due.ifEmpty { payments.take(1) } + pots.filter { it.day <= state.today + DAYS_EARLY }).sortedBy { it.day }
    shown.forEach { plan ->
        item(key = "${plan.direction}${plan.round}") { PlanCard(plan, state, navigation) }
    }
}

@Composable
private fun PlanCard(plan: CirclePlan, state: CircleUiState, navigation: CircleNavigation) {
    val isPot = plan.direction == CirclePaymentDirection.GOT_POT
    val isDue = plan.day <= state.today
    val amount = formatMoney(plan.amount, state.unit)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(if (isPot) R.string.circle_to_get else R.string.circle_to_pay, amount),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.circle_round_short, formatCount(plan.round)) + " · " +
                    dueText(LocalDays.start(plan.day), (plan.day - state.today).toInt()).asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isDue && !isPot && plan.day < state.today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            val onClick = { navigation.onMoney(if (isPot) CircleMoney.GET_POT else CircleMoney.PAY_IN, plan.round) }
            val size = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 4.dp)
            val label = stringResource(if (isPot) R.string.circle_got else R.string.circle_paid)
            if (isDue) {
                Button(onClick, modifier = size, enabled = !state.isBusy) { Text(label) }
            } else {
                QuietButton(onClick, modifier = size, enabled = !state.isBusy) { Text(label) }
            }
        }
    }
}

/** Who has which turn. Whoever only keeps their own payments sees their own. */
private fun LazyListScope.turns(book: CircleBook, state: CircleUiState, onMove: (CircleMember) -> Unit) {
    val shown = if (book.circle.isOrganiser) book.members else book.mine
    if (shown.isEmpty()) return
    item(key = "turns") {
        SectionHeading(
            stringResource(if (book.circle.isOrganiser) R.string.circle_turns else R.string.circle_my_turns), modifier = Modifier.padding(top = 8.dp)
        )
    }
    item(key = "turn_lines") {
        Card(modifier = Modifier.fillMaxWidth()) {
            shown.sortedBy { it.place ?: Int.MAX_VALUE }.forEachIndexed { index, member ->
                val canMove = !state.isBusy && remember(book, state.today) { book.swapTargets(member, state.today) }.isNotEmpty()
                TurnLine(book, member, isFirst = index == 0, onClick = if (canMove) ({ onMove(member) }) else null)
            }
        }
    }
}

/** What went in and out of the user's own pocket, the newest first. */
private fun LazyListScope.history(book: CircleBook, unit: MoneyUnit, onTakeBack: (CirclePayment) -> Unit) {
    val ids = book.mine.mapTo(HashSet()) { it.id }
    val own = book.payments.filter { it.memberId in ids }.sortedWith(compareByDescending<CirclePayment> { it.day }.thenByDescending { it.createdAt })
    if (own.isEmpty()) return
    item(key = "history") { SectionHeading(stringResource(R.string.circle_my_payments), modifier = Modifier.padding(top = 8.dp)) }
    item(key = "history_lines") {
        Card(modifier = Modifier.fillMaxWidth()) {
            own.forEachIndexed { index, payment -> HistoryLine(payment, unit, isFirst = index == 0, onClick = { onTakeBack(payment) }) }
        }
    }
}
