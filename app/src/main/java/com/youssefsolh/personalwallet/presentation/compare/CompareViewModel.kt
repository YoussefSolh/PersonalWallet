package com.youssefsolh.personalwallet.presentation.compare

import com.youssefsolh.personalwallet.domain.model.transactionCount
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.CompareBalanceUseCase
import com.youssefsolh.personalwallet.domain.usecase.Comparison
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.usecase.TickedBalance
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.keepForm
import com.youssefsolh.personalwallet.presentation.viewmodel.keptForm
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Compares one wallet with the bank. Every tick is saved at once, so the comparison can be left and
 * gone on with later.
 */
@HiltViewModel
class CompareViewModel @Inject constructor(
    private val compareBalance: CompareBalanceUseCase,
    private val listTransactions: ListTransactionsUseCase,
    private val savedEntries: SavedEntries,
    private val savedState: SavedStateHandle,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(CompareUiState())
    val uiState: StateFlow<CompareUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** Which entries are listed. */
    private data class Query(
        val openedAt: Long = 0L,
        /** Also those that were ticked before the page was opened. */
        val withEarlier: Boolean = false,
        val limit: Int = PAGE_SIZE,
        val today: Long = 0L,
        val attempt: Int = 0
    )

    private val query = MutableStateFlow(Query())
    private var walletId: String? = null

    /** Starts the comparison. Calling it again changes nothing. */
    fun start(walletId: String) {
        if (this.walletId != null) return
        this.walletId = walletId
        val kept = savedState.keptForm()
        query.value = Query(
            // What is ticked from here on stays in the list, so that a slip can be put right
            openedAt = kept?.get("opened")?.toLongOrNull() ?: now(),
            withEarlier = kept?.get("earlier").toBoolean(),
            today = LocalDays.number(now())
        )
        _uiState.update { it.copy(bank = kept?.get("bank").orEmpty(), withEarlier = query.value.withEarlier) }
        savedState.keepForm {
            mapOf(
                "bank" to _uiState.value.bank,
                "opened" to query.value.openedAt.toString(),
                "earlier" to query.value.withEarlier.toString()
            )
        }
        watchTicks(walletId)
        watchList(walletId)
        watchSuspect(walletId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchTicks(walletId: String) {
        viewModelScope.launch {
            query.map { it.today to it.attempt }.distinctUntilChanged()
                .flatMapLatest { loading { compareBalance.observe(walletId, now()) } }
                .collect { result ->
                    _uiState.update { state ->
                        result.fold(
                            onSuccess = { ticked ->
                                state.copy(ticked = ticked, loadError = uiText(R.string.error_wallet_not_found).takeIf { ticked == null })
                            },
                            onFailure = { e -> state.copy(loadError = e.toUiText(R.string.wallet_load_failed)) }
                        )
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchList(walletId: String) {
        viewModelScope.launch {
            query.flatMapLatest { query ->
                val filter = TransactionFilter(
                    walletId = walletId,
                    uncheckedSince = query.openedAt.takeUnless { query.withEarlier },
                    end = LocalDays.end(query.today)
                )
                loading { listTransactions(filter, query.limit) }
            }.collect { result ->
                _uiState.update { state ->
                    result.fold(
                        onSuccess = { state.copy(days = it.days, hasMore = it.hasMore, today = now(), isListLoaded = true) },
                        onFailure = { e -> state.copy(loadError = e.toUiText(R.string.transactions_load_failed)) }
                    )
                }
            }
        }
    }

    /** Looks for an entry that explains the difference, each time that is another one. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchSuspect(walletId: String) {
        viewModelScope.launch {
            combine(_uiState.map { it.difference }.distinctUntilChanged(), _uiState.map { it.days }.distinctUntilChanged()) { difference, _ -> difference }
                .mapLatest { difference ->
                    if (difference == null) {
                        null
                    } else {
                        withContext(background) { resultOf { compareBalance.findSuspect(walletId, difference, now()) } }
                            .onFailure { Log.w(TAG, "Looking for what explains the difference failed", it) }
                            .getOrNull()
                    }
                }
                .collect { suspect -> _uiState.update { it.copy(suspect = suspect) } }
        }
    }

    /** A failure ends this query, but not the page: [retry] asks again. */
    private fun <T> loading(load: suspend () -> Flow<T>): Flow<Result<T>> =
        flow { emitAll(load().map { Result.success(it) }) }.flowOn(background).catch { e ->
            Log.w(TAG, "Loading a comparison failed", e)
            emit(Result.failure(e))
        }

    fun retry() {
        _uiState.update { it.copy(loadError = null) }
        query.update { it.copy(attempt = it.attempt + 1) }
    }

    /** The screen came to the front. Another day may have begun since the last time. */
    fun onShown() = query.update { if (walletId == null) it else it.copy(today = LocalDays.number(now())) }

    fun onBankChanged(text: String) = _uiState.update { it.copy(bank = MoneyParser.shorten(text)) }

    fun onEarlierShown(shown: Boolean) {
        _uiState.update { it.copy(withEarlier = shown) }
        query.update { it.copy(withEarlier = shown, limit = PAGE_SIZE) }
    }

    fun loadMore() {
        // The list on the screen may still be the one for the previous limit
        if (_uiState.value.hasMore && _uiState.value.rows.transactionCount() >= query.value.limit) query.update { it.copy(limit = it.limit + PAGE_SIZE) }
    }

    fun tick(transactionId: String, isFound: Boolean) = act { compareBalance.tick(transactionId, isFound) }

    fun tickAll() {
        val walletId = walletId ?: return
        act {
            compareBalance.tickAll(walletId, now()).onSuccess { ticked ->
                if (ticked.isNotEmpty()) _uiState.update { it.copy(message = uiText(R.string.compare_all_ticked), tickedAtOnce = ticked) }
            }
        }
    }

    /** Takes back [tickAll]. */
    fun untick(transactionIds: List<String>) = act { compareBalance.untick(transactionIds) }

    /** Books the difference. The frame of the app says so, and can undo it. */
    fun adjust() {
        val walletId = walletId ?: return
        val state = _uiState.value
        val ticked = state.ticked ?: return
        val wallet = ticked.wallet
        val difference = state.difference ?: return
        // One at a time: a second tap would book it again before the first has counted
        if (state.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        act {
            compareBalance.adjust(walletId, difference, seen = ticked.amount, now())
                .onSuccess { booked ->
                    if (booked != null) {
                        savedEntries.announce(uiText(R.string.compare_adjusted, UiText.Money(difference, wallet.unit)), SavedEntry(booked))
                    }
                }
                .map { }
                .also { _uiState.update { it.copy(isSaving = false) } }
        }
    }

    private fun act(change: suspend () -> Result<Any>) {
        viewModelScope.launch {
            change().onFailure { e ->
                Log.w(TAG, "Saving a comparison failed", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.compare_save_failed), tickedAtOnce = null) }
            }
        }
    }

    fun onMessageShown() = _uiState.update { it.copy(message = null, tickedAtOnce = null) }

    private companion object {
        const val TAG = "CompareViewModel"
        const val PAGE_SIZE = 200
    }
}

data class CompareUiState(
    /** Null until it has been read. */
    val ticked: TickedBalance? = null,
    /** What the bank has, as the user types it. Plain text, see [MoneyParser.parsePlain]. */
    val bank: String = "",
    /** What is not ticked, and what was ticked or changed since the page was opened. */
    val days: List<TransactionDay> = emptyList(),
    val hasMore: Boolean = false,
    /** The list has all entries, also those that were ticked before. */
    val withEarlier: Boolean = false,
    /** An entry that is just as much as the difference. */
    val suspect: ListedTransaction? = null,
    /** Any moment of the current day. */
    val today: Long = 0L,
    val isListLoaded: Boolean = false,
    /** The difference is being booked. */
    val isSaving: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null,
    /** Comes with the message that all entries were ticked, for its Undo button. */
    val tickedAtOnce: List<String>? = null
) {
    val wallet: Wallet? get() = ticked?.wallet
    val isLoading: Boolean get() = ticked == null || !isListLoaded
    val rows: Sequence<ListedTransaction> get() = days.asSequence().flatMap { it.rows }

    /** Null until there is a number to compare with. */
    val comparison: Comparison?
        get() {
            val unit = wallet?.unit ?: return null
            return MoneyParser.parsePlainOrNull(bank, unit.decimals, allowZero = true, allowNegative = true)
                // The bank says what is owed on a card, and that is a balance below zero
                ?.let { if (wallet?.isCard == true) it.negate() else it }
                ?.let { ticked?.compareWith(it) }
        }

    /** Without a single tick it would only say how much was booked so far, which helps nobody. */
    val hasBegun: Boolean get() = ticked != null && (ticked.tickedCount > 0 || ticked.openCount == 0)

    val difference: BigDecimal? get() = (comparison as? Comparison.Difference)?.amount?.takeIf { hasBegun }
}
