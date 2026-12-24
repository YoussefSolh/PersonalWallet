package com.youssefsolh.personalwallet.presentation.goals

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GoalsOverview
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.decimalsNeeded
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.keepForm
import com.youssefsolh.personalwallet.presentation.viewmodel.keptForm
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** One savings goal: how far it is, what fills it, its history, and closing it. */
@HiltViewModel
class GoalViewModel @Inject constructor(
    private val observeGoals: ObserveGoalsUseCase,
    private val walletRepository: WalletRepository,
    private val listTransactions: ListTransactionsUseCase,
    private val recurringRepository: RecurringTransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val goalUseCase: SavingsGoalUseCase,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(GoalUiState())
    val uiState: StateFlow<GoalUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null
    private var wallets: List<Wallet> = emptyList()

    /** The question that was open when Android closed the app, with what was filled in there. */
    private var keptClosing: Map<String, String?>? = savedState.keptForm()

    init {
        savedState.keepForm {
            _uiState.value.closing?.let {
                mapOf(
                    "deletion" to it.isDeletion.toString(),
                    "wallet" to it.transfer.toWalletId,
                    "amount" to it.transfer.amount,
                    "received" to it.transfer.receivedInput
                )
            } ?: keptClosing
        }
    }

    /** Reads the goal again. The screen calls it each time it comes to the front, because the plan depends on the day. */
    fun refresh(goalId: String) {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            load(goalId)
                .catch { e ->
                    Log.w(TAG, "Loading a savings goal failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.goal_load_failed)) }
                }
                .collect { show(goalId, it) }
        }
    }

    private fun load(goalId: String): Flow<Loaded> = flow {
        emitAll(
            combine(
                observeGoals(),
                walletRepository.getAllWallets(),
                listTransactions(TransactionFilter(walletId = goalId)),
                recurringRepository.getAll()
            ) { overview, wallets, transactions, rules -> Loaded(overview, wallets, transactions.days, rules) }
        )
    }

    private fun show(goalId: String, loaded: Loaded) {
        val goal = loaded.overview.find(goalId)
        wallets = loaded.wallets
        val byId = loaded.wallets.associateBy { it.id }
        _uiState.update { state ->
            if (goal == null) {
                // Gone because this screen deleted it is not an error
                val isExpected = state.isDeleted || state.isBusy
                return@update state.copy(
                    isLoading = false,
                    loadError = if (isExpected) null else uiText(R.string.error_goal_not_found)
                )
            }
            state.copy(
                goal = goal,
                history = loaded.history,
                today = System.currentTimeMillis(),
                regularTransfers = loaded.rules.filter { it.toWalletId == goalId }
                    .map { RegularTransfer(it, it.fromWalletId?.let(byId::get)) },
                // Something may be booked while the question is on the screen
                closing = state.closing?.about(goal, loaded.wallets),
                isLoading = false,
                loadError = null
            )
        }
        val kept = keptClosing
        if (goal != null && kept != null) {
            keptClosing = null
            startClosing(kept["deletion"].toBoolean(), kept)
        }
    }

    fun startFinishing() = startClosing(isDeletion = false)

    fun startDeleting() = startClosing(isDeletion = true)

    /**
     * Asks before the goal is closed, and where its money goes. The wallet used last is chosen
     * already, unless there is something [kept] from before.
     */
    private fun startClosing(isDeletion: Boolean, kept: Map<String, String?>? = null) {
        val state = _uiState.value
        val goal = state.goal ?: return
        if (state.isBusy) return
        viewModelScope.launch {
            val currencies = resultOf { currencyRepository.getAllCurrencies().first() }.getOrDefault(emptyList())
            val everyday = wallets.everyday()
            val suggestedId = (state.history.lastWalletAmong(everyday) ?: everyday.firstOrNull())?.id
            val transfer = TransferUiState(
                currencies = currencies,
                fromWalletId = goal.id,
                toWalletId = if (kept != null) kept["wallet"] else suggestedId,
                amount = kept?.get("amount").orEmpty(),
                receivedInput = kept?.get("received"),
                isLoading = false
            )
            _uiState.update { it.copy(closing = GoalClosing(isDeletion, transfer, suggestedId).about(goal, wallets)) }
        }
    }

    fun onClosingWalletSelected(wallet: Wallet) = updateClosing {
        it.copy(transfer = it.transfer.copy(toWalletId = wallet.id, receivedInput = null, toError = null, receivedError = null))
    }

    /** What arrived in the wallet, when it differs from the saved rate. */
    fun onClosingReceivedChanged(text: String) = updateClosing {
        it.copy(transfer = it.transfer.copy(receivedInput = MoneyParser.shorten(text), receivedError = null))
    }

    fun stopClosing() = _uiState.update { if (it.isBusy) it else it.copy(closing = null) }

    private fun updateClosing(change: (GoalClosing) -> GoalClosing) =
        _uiState.update { it.copy(closing = it.closing?.let(change)) }

    fun close() {
        val state = _uiState.value
        val goal = state.goal ?: return
        val closing = state.closing ?: return
        if (state.isBusy || state.isDeleted) return

        val transfer = closing.transfer
        val received = if (closing.asksWhatArrived) MoneyParser.parsePlain(transfer.received, transfer.receivedDecimals) else null
        val toError = if (closing.needsWallet && transfer.toWallet == null) uiText(R.string.error_wallet_required) else null
        if (toError != null || received is MoneyParser.Result.Error) {
            val receivedError = (received as? MoneyParser.Result.Error)?.toUiText(transfer.receivedDecimals)
            updateClosing { it.copy(transfer = it.transfer.copy(toError = toError, receivedError = receivedError)) }
            return
        }

        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val walletId = transfer.toWallet?.id.takeIf { closing.needsWallet }
            val arrived = (received as? MoneyParser.Result.Ok)?.value
            if (closing.isDeletion) {
                goalUseCase.delete(goal.id, walletId, arrived).fold(
                    onSuccess = {
                        savedEntries.announce(uiText(R.string.deleted_notice, goal.wallet.name))
                        _uiState.update { it.copy(isBusy = false, isDeleted = true, closing = null) }
                    },
                    onFailure = { fail(it, R.string.goal_delete_failed) }
                )
            } else {
                goalUseCase.finish(goal.id, walletId, arrived).fold(
                    onSuccess = { _uiState.update { it.copy(isBusy = false, closing = null) } },
                    onFailure = { fail(it, R.string.goal_finish_failed) }
                )
            }
        }
    }

    fun reopen() {
        val state = _uiState.value
        val goal = state.goal ?: return
        if (state.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            goalUseCase.reopen(goal.id).fold(
                onSuccess = { _uiState.update { it.copy(isBusy = false) } },
                onFailure = { fail(it, R.string.goal_reopen_failed) }
            )
        }
    }

    private fun fail(cause: Throwable, fallback: Int) =
        _uiState.update { it.copy(isBusy = false, closing = null, message = cause.toUiText(fallback)) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private class Loaded(
        val overview: GoalsOverview,
        val wallets: List<Wallet>,
        val history: List<TransactionDay>,
        val rules: List<RecurringTransaction>
    )

    private companion object {
        const val TAG = "GoalViewModel"
    }
}

/** The one of [wallets] that the goal last got money from or gave money to. */
internal fun List<TransactionDay>.lastWalletAmong(wallets: List<Wallet>): Wallet? =
    asSequence().flatMap { it.rows }.map { it.item.transaction }.firstNotNullOfOrNull { transaction ->
        wallets.firstOrNull { it.id == transaction.fromWalletId || it.id == transaction.toWalletId }
    }

/** A recurring transfer into the goal. The wallet is null once it has been deleted. */
data class RegularTransfer(val rule: RecurringTransaction, val wallet: Wallet?)

/** The question before a goal is finished or deleted. */
data class GoalClosing(
    val isDeletion: Boolean,
    /** Everything there is, from the goal into a wallet. */
    val transfer: TransferUiState,
    /** The wallet that the app had chosen. */
    val suggestedWalletId: String? = null
) {
    /** Whether the user has filled in something that would be lost with the question. */
    val hasChanges: Boolean get() = transfer.toWalletId != suggestedWalletId || transfer.receivedInput != null

    private val balance: BigDecimal get() = transfer.fromWallet?.balance ?: BigDecimal.ZERO

    /** There is something in the goal, so somebody has to say where it goes. */
    val needsWallet: Boolean get() = balance.signum() != 0

    /** More was taken out than put in, so the wallet makes up for it. */
    val isLacking: Boolean get() = balance.signum() < 0

    /** Between currencies the user can correct what arrives. */
    val asksWhatArrived: Boolean get() = balance.signum() > 0 && transfer.isCrossCurrency

    val hasNoWallet: Boolean get() = needsWallet && transfer.destinationChoices.isEmpty()

    internal fun about(goal: SavingsGoal, wallets: List<Wallet>): GoalClosing {
        // All of it is moved, also what has more decimals than the currency has now
        val decimals = maxOf(goal.wallet.currencyDecimals, goal.saved.decimalsNeeded())
        val amount = MoneyFormatter.plain(goal.saved.abs(), decimals)
        return copy(
            transfer = transfer.copy(
                wallets = wallets.forTransfers().filterNot { it.id == goal.id } + goal.wallet.copy(currencyDecimals = decimals),
                amount = amount,
                receivedInput = transfer.receivedInput.takeIf { amount == transfer.amount }
            )
        )
    }
}

data class GoalUiState(
    val goal: SavingsGoal? = null,
    /** What went in and out, the newest first. */
    val history: List<TransactionDay> = emptyList(),
    /** Any moment of the current day. */
    val today: Long = 0L,
    val regularTransfers: List<RegularTransfer> = emptyList(),
    /** Set while the user is asked before the goal is closed. */
    val closing: GoalClosing? = null,
    val isLoading: Boolean = true,
    /** The goal is being finished, deleted or opened again. */
    val isBusy: Boolean = false,
    /** The goal was deleted from this screen, which should now close. */
    val isDeleted: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val hasRunningTransfer: Boolean get() = regularTransfers.any { !it.rule.isPaused }
}
