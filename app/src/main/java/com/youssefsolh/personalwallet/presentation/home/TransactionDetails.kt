package com.youssefsolh.personalwallet.presentation.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.RecordOwner
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.canBeRepeated
import com.youssefsolh.personalwallet.domain.model.isSplit
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.belongsElsewhere
import com.youssefsolh.personalwallet.presentation.tags.TagsFact
import com.youssefsolh.personalwallet.presentation.people.withSetOffs
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FORM_WIDTH
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.common.messageRes
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.ui.common.transactionTitle
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar

/** Opens the loan or the savings circle that a transaction belongs to. Null where nothing can be opened. */
val LocalOpenOwner = staticCompositionLocalOf<((RecordOwner) -> Unit)?> { null }

/** What can be done with a transaction once its details are open. */
class TransactionActions(
    val state: TransactionActionsState = TransactionActionsState(),
    /** The wallet is the one the list sees the transaction from. */
    val onEdit: (walletId: String, transactionId: String) -> Unit = { _, _ -> },
    val onRepeat: (transactionId: String) -> Unit = {},
    val onOpenDebts: () -> Unit = {},
    val onDelete: (Transaction) -> Unit = {},
    val onUndo: (DeletedTransaction) -> Unit = {},
    /** To the question whether the one in [TransactionActionsState.asksAbout] is to be deleted. */
    val onAnswer: (isConfirmed: Boolean) -> Unit = {},
    val onMessageShown: () -> Unit = {},
    /** Says what a transfer cost, or which transfer a fee is of. */
    val fee: @Composable (Transaction) -> Unit = {},
    /** Shows the photos that belong to the transaction, with the ways to add and delete one. */
    val photos: @Composable (transactionId: String) -> Unit = {}
)

/** Which transaction of a list is open. Kept by its id, so that it survives the screen being rebuilt. */
class OpenTransaction internal constructor(private val id: String?, private val onChange: (String?) -> Unit) {
    fun open(row: ListedTransaction) = onChange(row.id)

    internal fun close() = onChange(null)

    /** Hands over to a page beside the list what is open over it. */
    @Composable
    internal fun MoveBeside(onOpenDetails: (transactionId: String) -> Unit) {
        val open = id ?: return
        val openBeside = opening(open) { onOpenDetails(open) }
        LaunchedEffect(open) {
            close()
            openBeside()
        }
    }

    /** Null also when it left the list while it was open. */
    internal fun findIn(rows: Sequence<ListedTransaction>): ListedTransaction? =
        id?.let { rows.firstOrNull { row -> row.id == it } }
}

@Composable
fun rememberOpenTransaction(): OpenTransaction {
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    return OpenTransaction(id) { id = it }
}

/**
 * Shows the details of the transaction that was tapped, and the messages about what was done with
 * it. A tap on a transaction does the same in every list because every list uses this.
 */
@Composable
fun TransactionDetailsHost(
    open: OpenTransaction,
    rows: Sequence<ListedTransaction>,
    actions: TransactionActions,
    snackbarHostState: SnackbarHostState
) {
    val undoable = actions.state.undoable
    SnackbarMessageEffect(
        message = actions.state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown,
        actionLabel = undoable?.let { stringResource(R.string.action_undo) },
        actionKey = undoable,
        onAction = { undoable?.let(actions.onUndo) }
    )

    if (actions.state.asksAbout != null) {
        ConfirmDialog(
            title = stringResource(R.string.share_delete_title),
            message = withSetOffs(stringResource(R.string.share_delete_message), actions.state.paidBack),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = { actions.onAnswer(true) },
            onDismiss = { actions.onAnswer(false) }
        )
    }

    val row = open.findIn(rows) ?: return
    val view = LocalView.current
    WholeBottomSheet(onDismiss = open::close) {
        TransactionDetailsContent(
            row = row,
            onEdit = {
                open.close()
                actions.onEdit(row.item.currentWalletId, row.id)
            },
            onRepeat = {
                open.close()
                actions.onRepeat(row.id)
            },
            onDelete = {
                open.close()
                // It is gone at once and can be brought back, so there is no question before it
                view.confirmTick()
                actions.onDelete(row.item.transaction)
            },
            onOpenDebts = {
                open.close()
                actions.onOpenDebts()
            },
            fee = actions.fee,
            photos = actions.photos
        )
    }
}

/** The same details as a page of their own, for a wide window. [list] is the page they were opened from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailsPage(
    id: String,
    list: ViewModelStoreOwner,
    onNavigateBack: () -> Unit,
    onEdit: (walletId: String, transactionId: String) -> Unit,
    onRepeat: (transactionId: String) -> Unit,
    onOpenDebts: () -> Unit,
    viewModel: TransactionDetailsViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel(list)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(id) { viewModel.start(id) }
    // Deleted here, in its form or anywhere else
    LaunchedEffect(state.isGone) { if (state.isGone) onNavigateBack() }
    TransactionDetailsPageContent(
        state = state,
        actions = transactionActions(actionsViewModel, onEdit, onRepeat, onOpenDebts),
        onNavigateBack = onNavigateBack,
        onRetry = viewModel::retry
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailsPageContent(
    state: TransactionDetailsState,
    actions: TransactionActions,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit = {}
) {
    val view = LocalView.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.panes_details)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).inTheMiddle(FORM_WIDTH)) {
            val row = state.row
            when {
                state.error != null -> ErrorState(message = state.error.asString(), onRetry = onRetry)

                row == null -> LoadingState()

                else -> TransactionDetailsContent(
                    row = row,
                    onEdit = { actions.onEdit(row.item.currentWalletId, row.id) },
                    onRepeat = { actions.onRepeat(row.id) },
                    onDelete = {
                        view.confirmTick()
                        actions.onDelete(row.item.transaction)
                    },
                    onOpenDebts = actions.onOpenDebts,
                    fee = actions.fee,
                    photos = actions.photos
                )
            }
        }
    }
}

/** Everything about one transaction, and what can be done with it. */
@Composable
fun TransactionDetailsContent(
    row: ListedTransaction,
    onEdit: () -> Unit,
    onRepeat: () -> Unit,
    onDelete: () -> Unit,
    onOpenDebts: () -> Unit,
    fee: @Composable (Transaction) -> Unit = {},
    photos: @Composable (transactionId: String) -> Unit = {}
) {
    val transaction = row.item.transaction
    val belongsToDebt = transaction.categoryId in SystemCategories.personDebtIds
    // The interest of a loan is an ordinary expense, and only the loan knows that it is its own
    val elsewhere = transaction.belongsElsewhere ?: DomainError.TRANSACTION_BELONGS_TO_LOAN.takeIf { row.owner is RecordOwner.Loan }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategoryAvatar(icon = row.item.category?.icon ?: "💰", colorHex = row.item.category?.color, size = 48.dp)
            Text(
                text = transactionTitle(row.item),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
        }
        Column(modifier = Modifier.semantics(mergeDescendants = true) { }) {
            Text(
                text = amountText(row),
                style = MaterialTheme.typography.headlineMedium,
                color = amountColor(row)
            )
            arrivedText(row)?.let {
                Text(
                    text = stringResource(R.string.debts_received, it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Facts(row, fee)
        photos(row.id)
        elsewhere?.let { Text(stringResource(it.messageRes()), style = MaterialTheme.typography.bodyMedium) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (belongsToDebt) {
                FilledTonalButton(onClick = onOpenDebts) { ButtonContent(R.drawable.symbol_handshake, stringResource(R.string.debts_title)) }
            } else if (elsewhere != null) {
                row.owner?.let { OwnerButton(it) }
            } else {
                FilledTonalButton(onClick = onEdit) {
                    // A fee is changed where it was entered
                    ButtonContent(R.drawable.symbol_edit, stringResource(if (transaction.isTransferFee) R.string.fee_edit else R.string.action_edit))
                }
                if (transaction.canBeRepeated) {
                    QuietButton(onClick = onRepeat) { ButtonContent(R.drawable.symbol_repeat, stringResource(R.string.action_repeat)) }
                }
                QuietButton(
                    onClick = onDelete,
                    isDestructive = true
                ) { ButtonContent(R.drawable.symbol_delete, stringResource(R.string.action_delete)) }
            }
        }
    }
}

/** The way to the only place where it can be changed. */
@Composable
private fun OwnerButton(owner: RecordOwner) {
    val open = LocalOpenOwner.current ?: return
    FilledTonalButton(onClick = { open(owner) }) {
        when (owner) {
            is RecordOwner.Loan -> ButtonContent(R.drawable.symbol_account_balance, stringResource(R.string.owner_open_loan))
            is RecordOwner.Circle -> ButtonContent(R.drawable.symbol_autorenew, stringResource(R.string.owner_open_circle))
        }
    }
}

@Composable
private fun ButtonContent(@DrawableRes icon: Int, label: String) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(label)
}

@Composable
private fun Facts(row: ListedTransaction, fee: @Composable (Transaction) -> Unit) {
    val transaction = row.item.transaction
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (transaction.type == TransactionType.TRANSFER) {
            Fact(stringResource(R.string.type_transfer), transferRoute(row))
        } else {
            // Otherwise it is in the title already
            if (transaction.isSplit) {
                Parts(row.item)
            } else if (transaction.userDescription.isNotEmpty() || transaction.isTransferFee) {
                Fact(
                    stringResource(R.string.transaction_category_label),
                    categoryDisplayName(transaction.categoryId, row.item.category?.name)
                )
            }
            Fact(
                stringResource(if (transaction.isPaidByOthers) R.string.share_payer else R.string.wallet_title_fallback),
                row.sharing?.payer ?: ownWalletName(row)
            )
        }
        SharedWith(row)
        fee(transaction)
        Fact(stringResource(R.string.transaction_date_label), formatDateTime(transaction.timestamp))
        TagsFact(transaction)
        if (transaction.isDebt) {
            Fact(
                stringResource(R.string.transaction_debt_open),
                stringResource(if (transaction.debtSettled) R.string.debt_settled else R.string.debt_not_settled)
            )
        }
        if (transaction.isChecked) Fact(stringResource(R.string.compare_fact), stringResource(R.string.compare_found))
    }
}

/** What a transaction in several categories is made of, one line for each part. */
@Composable
private fun Parts(item: TransactionWithCategory) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
        text = stringResource(R.string.split_title),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
    item.transaction.parts.forEachIndexed { index, part ->
        val category = item.partCategories.getOrNull(index)
        Row(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryAvatar(icon = category?.icon ?: "💰", colorHex = category?.color, size = 32.dp)
            Column(Modifier.weight(1f)) {
                Text(categoryDisplayName(part.categoryId, category?.name), style = MaterialTheme.typography.bodyLarge)
                if (part.description.isNotEmpty()) {
                    Text(
                        text = part.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(formatMoney(part.amount, item.unit), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Who has which part of a shared expense, and what has been paid back of it. */
@Composable
private fun SharedWith(row: ListedTransaction) {
    val transaction = row.item.transaction
    val total = transaction.sharedTotal ?: return
    val unit = row.item.unit
    if ((row.sharing?.lentHere?.signum() ?: 0) > 0) Fact(stringResource(R.string.share_my_part_label), formatMoney(transaction.amount, unit))
    else Fact(stringResource(R.string.share_total), formatMoney(total, unit))
    row.sharing?.debts.orEmpty().forEach { item ->
        val parts = listOfNotNull(
            // The user's own part stands at the top already when somebody else has paid
            formatMoney(item.debt.amount, unit).takeUnless { transaction.isPaidByOthers },
            when {
                item.isSettled -> stringResource(R.string.debt_settled)
                item.paid.signum() > 0 -> stringResource(R.string.share_paid_back, formatMoney(item.paid, unit))
                item.debt.direction == DebtDirection.LENT -> stringResource(R.string.debt_owes_you)
                else -> stringResource(R.string.debt_you_owe)
            }
        )
        Fact(item.debt.person, parts.joinToString(" · "))
    }
}

/** A name and what goes with it, read as one. */
@Composable
fun Fact(name: String, value: String) {
    Column(modifier = Modifier.semantics(mergeDescendants = true) { }) {
        Text(text = name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}
