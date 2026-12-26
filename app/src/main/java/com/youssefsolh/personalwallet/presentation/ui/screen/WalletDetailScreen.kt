package com.youssefsolh.personalwallet.presentation.ui.screen

import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.CsvFormat
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.usecase.CardOverview
import com.youssefsolh.personalwallet.domain.util.canHaveDebitCards
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isLow
import com.youssefsolh.personalwallet.presentation.accounts.AccountActions
import com.youssefsolh.personalwallet.presentation.accounts.AccountDetails
import com.youssefsolh.personalwallet.presentation.accounts.AccountPart
import com.youssefsolh.personalwallet.presentation.accounts.AccountViewModel
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardRoute
import com.youssefsolh.personalwallet.presentation.accounts.enterInterest
import com.youssefsolh.personalwallet.presentation.cards.CardActions
import com.youssefsolh.personalwallet.presentation.cards.CardPart
import com.youssefsolh.personalwallet.presentation.cards.CardViewModel
import com.youssefsolh.personalwallet.presentation.home.FilterSheet
import com.youssefsolh.personalwallet.presentation.home.FittingText
import com.youssefsolh.personalwallet.presentation.home.MoneyList
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.SearchAndFilterButtons
import com.youssefsolh.personalwallet.presentation.home.SearchBar
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActionsViewModel
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsHost
import com.youssefsolh.personalwallet.presentation.home.foundTransactions
import com.youssefsolh.personalwallet.presentation.home.rememberListStateFor
import com.youssefsolh.personalwallet.presentation.home.rememberOpenTransaction
import com.youssefsolh.personalwallet.presentation.home.rememberSearchControls
import com.youssefsolh.personalwallet.presentation.home.transactionActions
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailViewModel

/** What the wallet screen can ask for, beyond going to another screen. */
class WalletDetailActions(
    val onDeleteWallet: () -> Unit = {},
    val onExport: (detailed: Boolean) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun WalletDetailScreen(
    walletId: String,
    onNavigateBack: () -> Unit,
    onNavigateToAddTransaction: (String) -> Unit,
    onNavigateToTransfer: (String) -> Unit = {},
    onNavigateToEditWallet: (String) -> Unit = {},
    onNavigateToCompare: (String) -> Unit = {},
    onNavigateToEditTransaction: (String, String) -> Unit = { _, _ -> },
    onRepeatTransaction: (transactionId: String) -> Unit = {},
    onNavigateToDebts: () -> Unit = {},
    onPayCard: (cardId: String) -> Unit = {},
    onOpenRule: (ruleId: String) -> Unit = {},
    /** On the page of a credit card: when its bills are mentioned. */
    cardReminders: @Composable () -> Unit = {},
    onOpen: (route: Any) -> Unit = {},
    viewModel: WalletDetailViewModel = hiltViewModel(),
    cardViewModel: CardViewModel = hiltViewModel(),
    accountViewModel: AccountViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val card by cardViewModel.card.collectAsStateWithLifecycle()
    val account by accountViewModel.details.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(walletId) { viewModel.loadWallet(walletId) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onShown()
        cardViewModel.onShown(walletId)
        accountViewModel.onShown(walletId)
    }
    GoOnWhenSaved(state.walletDeleted, onNavigateBack)

    // A finished export is handed to the system's share sheet once
    val shareTitle = stringResource(R.string.export_share_title)
    val shareSubject = stringResource(R.string.export_share_subject, state.wallet?.name.orEmpty())
    LaunchedEffect(state.exportedFile) {
        val file = state.exportedFile ?: return@LaunchedEffect
        viewModel.onExportShared()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = CsvFormat.MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, file)
            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        leaving { context.startActivity(Intent.createChooser(send, shareTitle)) }
    }

    val actions = remember(viewModel) {
        WalletDetailActions(
            onDeleteWallet = viewModel::deleteWallet,
            onExport = viewModel::exportCsv,
            onMessageShown = viewModel::clearMessage
        )
    }

    WalletDetailContent(
        state = state,
        actions = actions,
        searchActions = viewModel.searchActions,
        transactionActions = transactionActions(
            actionsViewModel, onNavigateToEditTransaction, onRepeatTransaction, onNavigateToDebts
        ),
        onNavigateBack = onNavigateBack,
        onAddTransaction = { onNavigateToAddTransaction(walletId) },
        onTransfer = { onNavigateToTransfer(walletId) },
        onEditWallet = { onNavigateToEditWallet(walletId) },
        onCompare = { onNavigateToCompare(walletId) },
        card = card,
        cardReminders = cardReminders,
        cardActions = CardActions(
            onPay = { onPayCard(walletId) },
            onEdit = { onNavigateToEditWallet(walletId) },
            onOpenPurchase = onOpenRule,
            onPayOff = cardViewModel::payOff
        ),
        account = account,
        accountActions = AccountActions(
            onEnterInterest = { onOpen(enterInterest(walletId, it)) },
            onInterestIsThere = accountViewModel::onInterestIsThere,
            onOpenCard = { onOpen(DebitCardRoute(cardId = it.id)) },
            onAddCard = { onOpen(DebitCardRoute(walletId = walletId)) },
            onIsDebitCard = { onOpen(DebitCardRoute(insteadOf = walletId)) }
        )
    )
}

private const val LONG_NAME = 12

/** Before there were debit cards, some people had to make a wallet of theirs. */
private val Wallet.mayBeDebitCard: Boolean
    get() = kind == WalletKind.NORMAL && (accountType == null || accountType == AccountType.PREPAID_CARD || accountType == AccountType.OTHER)

private enum class WalletDialog { NONE, EXPORT, DELETE_WALLET }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletDetailContent(
    state: WalletDetailUiState,
    actions: WalletDetailActions,
    searchActions: SearchActions,
    transactionActions: TransactionActions,
    onNavigateBack: () -> Unit,
    onAddTransaction: () -> Unit,
    onTransfer: () -> Unit,
    onEditWallet: () -> Unit,
    onCompare: () -> Unit = {},
    /** How it stands when it is a credit card. */
    card: CardOverview? = null,
    cardReminders: @Composable () -> Unit = {},
    cardActions: CardActions = CardActions(),
    account: AccountDetails = AccountDetails(),
    accountActions: AccountActions = AccountActions()
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    val controls = rememberSearchControls(state.list)
    val openTransaction = rememberOpenTransaction()
    var menuOpen by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(WalletDialog.NONE) }
    val wallet = state.wallet

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = wallet?.name ?: stringResource(R.string.wallet_title_fallback),
                        // Next to three buttons there is little room: a longer name gets two smaller lines
                        style = if ((wallet?.name?.length ?: 0) > LONG_NAME) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (wallet != null) {
                        SearchAndFilterButtons(state.list, controls, searchActions)
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(painterResource(R.drawable.symbol_more_vert), contentDescription = stringResource(R.string.action_more))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_transfer)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.symbol_swap_horiz), contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onTransfer()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.compare_title)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.symbol_done_all), contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onCompare()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_edit)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.symbol_edit), contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onEditWallet()
                                    }
                                )
                                if (wallet.canHaveDebitCards) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.debit_card_add)) },
                                        leadingIcon = { Icon(painterResource(R.drawable.symbol_payment_card), contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            accountActions.onAddCard()
                                        }
                                    )
                                }
                                if (wallet.mayBeDebitCard && account.cards.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.debit_card_belongs)) },
                                        leadingIcon = { Icon(painterResource(R.drawable.symbol_account_balance), contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            accountActions.onIsDebitCard()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_export)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.symbol_download), contentDescription = null) },
                                    enabled = !state.isExporting,
                                    onClick = {
                                        menuOpen = false
                                        dialog = WalletDialog.EXPORT
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_delete)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.symbol_delete), contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        dialog = WalletDialog.DELETE_WALLET
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (wallet != null) {
                AddButton(label = stringResource(R.string.wallet_add_transaction), onClick = onAddTransaction)
            }
        }
    ) { padding ->
        when {
            state.error != null -> ErrorState(
                message = state.error.asString(),
                modifier = Modifier.padding(padding),
                onRetry = searchActions.onRetry
            )

            wallet == null -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                SearchBar(state.list, controls, searchActions)
                MoneyList(rememberListStateFor(state.list)) {
                    item(key = "balance") { if (card != null && wallet.isCard) CardPart(card, cardActions) else BalanceCard(wallet) }
                    if (card != null && wallet.isCard) item(key = "reminders") { cardReminders() }
                    if (!wallet.isCard) item(key = "account") { AccountPart(account, wallet.unit, accountActions) }
                    foundTransactions(state.list, searchActions, onOpen = openTransaction::open, showWallet = false) {
                        EmptyState(
                            icon = R.drawable.symbol_receipt_long,
                            title = stringResource(R.string.wallet_empty_title),
                            message = stringResource(R.string.wallet_empty_message)
                        )
                    }
                }
            }
        }
    }
    FilterSheet(state.list, controls, searchActions, offersWallets = false)
    TransactionDetailsHost(openTransaction, state.list.rows, transactionActions, snackbarHostState)

    when (dialog) {
        WalletDialog.NONE -> Unit

        WalletDialog.EXPORT -> AlertDialog(
            onDismissRequest = { dialog = WalletDialog.NONE },
            title = { Text(stringResource(R.string.export_title)) },
            text = { Text(stringResource(R.string.export_message)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            dialog = WalletDialog.NONE
                            actions.onExport(false)
                        }
                    ) { Text(stringResource(R.string.export_basic)) }
                    TextButton(
                        onClick = {
                            dialog = WalletDialog.NONE
                            actions.onExport(true)
                        }
                    ) { Text(stringResource(R.string.export_detailed)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = WalletDialog.NONE }) { Text(stringResource(R.string.action_cancel)) }
            }
        )

        WalletDialog.DELETE_WALLET -> AlertDialog(
            onDismissRequest = { dialog = WalletDialog.NONE },
            title = { Text(stringResource(R.string.wallet_delete_title)) },
            text = {
                val message = stringResource(R.string.wallet_delete_message, wallet?.name.orEmpty())
                val more = if (state.leavesDebts) "\n\n" + stringResource(R.string.share_wallet_delete) else ""
                Text(message + more, modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialog = WalletDialog.NONE
                        actions.onDeleteWallet()
                    }
                ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = WalletDialog.NONE }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun BalanceCard(wallet: Wallet) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = stringResource(R.string.wallet_balance), style = MaterialTheme.typography.titleSmall)
            FittingText(
                text = formatMoney(wallet.balance, wallet.unit),
                style = MaterialTheme.typography.headlineLarge
            )
            Text(text = wallet.currency, style = MaterialTheme.typography.bodyMedium)
            wallet.lowBalance?.takeIf { wallet.isLow }?.let {
                Text(
                    text = stringResource(R.string.low_balance_note, formatMoney(it, wallet.unit)),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
            if (!wallet.isEveryday) {
                Text(text = stringResource(R.string.everyday_not), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            if (!wallet.isInTotal) {
                Text(text = stringResource(R.string.wallet_not_in_total), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
