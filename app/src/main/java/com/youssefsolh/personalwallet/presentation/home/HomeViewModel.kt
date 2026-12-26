package com.youssefsolh.personalwallet.presentation.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetMonthSpendingUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTightBudgetsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetUpcomingUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.MonthSpending
import com.youssefsolh.personalwallet.domain.usecase.UpcomingEntry
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject

/**
 * What people open the app for: how much there is, what was spent, what needs a look, and what was
 * written down last.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val getAllWallets: GetAllWalletsUseCase,
    private val currencyRepository: CurrencyRepository,
    private val listTransactions: ListTransactionsUseCase,
    private val getMonthSpending: GetMonthSpendingUseCase,
    private val getTightBudgets: GetTightBudgetsUseCase,
    private val getUpcoming: GetUpcomingUseCase,
    private val noticeSources: Set<@JvmSuppressWildcards HomeNoticeSource>,
    @Background private val background: CoroutineDispatcher,
    private val firstContent: FirstContent
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** How often everything was asked for again. The first time it is read at once, while the screen is being built. */
    private val asked = MutableStateFlow(0)
    private var wasShown = false

    /** Who has provided the notice on the screen. */
    private var noticeSource: HomeNoticeSource? = null

    init {
        observeOverview()
        observeNotices()
    }

    /**
     * Reads everything again. The screen calls it each time it comes to the front: a new day or
     * month may have begun, and budgets may have been changed. The first time, nothing is older
     * than the screen.
     */
    fun refresh() {
        if (wasShown) asked.update { it + 1 }
        wasShown = true
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        refresh()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeOverview() {
        viewModelScope.launch {
            asked.flatMapLatest { overview(now()) }.collect { change ->
                _uiState.update(change)
                firstContent.onReady()
            }
        }
    }

    /** Follows every change of the data. Emits what to change in the state, so that a failure does not end it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun overview(now: Long): Flow<(HomeUiState) -> HomeUiState> = flow<(HomeUiState) -> HomeUiState> {
        emitAll(
            combine(
                getAllWallets(),
                currencyRepository.getAllCurrencies(),
                // More than are shown, because a shared expense takes several of them into one row
                listTransactions(TransactionFilter(), limit = LATEST * 4),
                getUpcoming.observe(now = { now }).catch { e ->
                    // One part that can't be told is no reason to show none of the others
                    Log.w(TAG, "Loading what is due failed", e)
                    emit(emptyList())
                }
            ) { wallets, currencies, latest, upcoming ->
                val default = currencies.firstOrNull { it.isDefault }
                HomeUiState(
                    total = TotalBalance.of(wallets, currencies, default),
                    unit = default?.unit ?: MoneyUnit(symbol = ""),
                    currencyCode = default?.code.orEmpty(),
                    isTotalConverted = wallets.any { it.isInTotal && it.currency != default?.code },
                    upcoming = upcoming,
                    latest = latest.rows.take(LATEST),
                    wallets = wallets.everyday(),
                    today = now,
                    isLoading = false
                )
            }.mapLatest { overview ->
                overview.copy(
                    spending = getMonthSpending(now)
                        .onFailure { Log.w(TAG, "Adding up the month's spending failed", it) }
                        .getOrNull(),
                    budgets = getTightBudgets(now)
                        .onFailure { Log.w(TAG, "Loading budgets failed", it) }
                        .getOrNull()?.budgets.orEmpty().take(MAX_BUDGETS)
                )
            }.map { overview -> { shown -> overview.copy(notice = shown.notice) } }
        )
    }.flowOn(background).catch { e ->
        Log.w(TAG, "Loading Home failed", e)
        emit { it.copy(isLoading = false, error = e.toUiText(R.string.dashboard_load_failed)) }
    }

    /**
     * One notice at a time: the most important one of those that the parts of the app have right now.
     * Some of them look through a lot of data for it, and the screen must not stand still meanwhile.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeNotices() {
        if (noticeSources.isEmpty()) return
        viewModelScope.launch {
            // What is due depends on the day, and the app can be left open for longer than one
            asked.map { LocalDays.number(now()) }.distinctUntilChanged().flatMapLatest {
                combine(
                    // Sorted, so that two that are equally important don't take turns
                    noticeSources.sortedBy { it.javaClass.name }.map { source ->
                        source.observe()
                            .map { notice -> notice?.let { it to source } }
                            // Nobody has to wait for a source that takes its time, or fails
                            .onStart { emit(null) }
                            .catch { e ->
                                Log.w(TAG, "A notice failed", e)
                                emit(null)
                            }
                    }
                ) { notices -> notices.filterNotNull().minByOrNull { (notice, _) -> notice.importance } }
            }
                .flowOn(background)
                .collect { found ->
                    noticeSource = found?.second
                    _uiState.update { it.copy(notice = found?.first) }
                }
        }
    }

    fun dismissNotice() {
        val source = noticeSource ?: return
        viewModelScope.launch {
            resultOf { withContext(background) { source.onDismissed() } }
                .onFailure { Log.w(TAG, "Closing a notice failed", it) }
        }
    }

    private companion object {
        const val TAG = "HomeViewModel"
        const val LATEST = 5
        const val MAX_BUDGETS = 3
    }
}

data class HomeUiState(
    val total: TotalBalance = TotalBalance(BigDecimal.ZERO),
    /** How the total is written, in the default currency. */
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    val currencyCode: String = "",
    /** The total depends on exchange rates, because there are wallets in other currencies. */
    val isTotalConverted: Boolean = false,
    val notice: HomeNotice? = null,
    /** Null when nothing was spent. */
    val spending: MonthSpending? = null,
    /** Those that are close to their limit or over it. */
    val budgets: List<BudgetStatus> = emptyList(),
    /** What recurring transactions bring in the next days. */
    val upcoming: List<UpcomingEntry> = emptyList(),
    val latest: List<ListedTransaction> = emptyList(),
    /** Without savings goals, which have a page of their own. */
    val wallets: List<Wallet> = emptyList(),
    /** Any moment of the current day. */
    val today: Long = 0L,
    val isLoading: Boolean = true,
    val error: UiText? = null
) {
    /** Nothing was ever written down: Home shows the first step instead of its parts. */
    val isNew: Boolean get() = latest.isEmpty()

    /** Not even a wallet: there is no total to speak of. */
    val isEmpty: Boolean get() = isNew && wallets.isEmpty()
}
