package com.youssefsolh.personalwallet.presentation.home

import com.youssefsolh.personalwallet.domain.model.transactionCount
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionList
import com.youssefsolh.personalwallet.domain.model.TransactionSums
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.tagNamed
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.viewmodel.keepForm
import com.youssefsolh.personalwallet.presentation.viewmodel.keptForm
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone
import javax.inject.Inject

/**
 * Finds the transactions for a screen that lists them: the text to search for, the filters, a
 * long history read in steps, and what everything found adds up to. Each view model has one of
 * its own and calls [start] once.
 */
class TransactionSearch @Inject constructor(
    private val listTransactions: ListTransactionsUseCase,
    private val sumTransactions: SumTransactionsUseCase,
    private val categoryRepository: CategoryRepository,
    private val walletRepository: WalletRepository,
    private val tagRepository: TagRepository,
    private val debitCardRepository: DebitCardRepository,
    private val getPeriods: GetPeriodsUseCase,
    private val categoryNames: CategoryNames,
    @Background private val background: CoroutineDispatcher
) {
    private val _state = MutableStateFlow(TransactionSearchState())
    val state: StateFlow<TransactionSearchState> = _state.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var ownWalletId: String? = null

    /** All in one, so that nothing is looked up for a mixture of old and new wishes. */
    private data class Query(
        val text: String = "",
        val filters: ListFilters = ListFilters(),
        val limit: Int = PAGE_SIZE,
        val isTyping: Boolean = false,
        /** Which day it is, and where. "Today" and "this month" are others when it changes. */
        val day: Pair<Long, String>? = null,
        val attempt: Int = 0
    )

    private val query = MutableStateFlow(Query())

    /**
     * Starts reading in [scope]. With [ownWalletId] it is the list of that wallet. The filters are
     * [initial], unless [savedState] still has what was set when Android closed the app.
     *
     * A change of the search or of a filter ends the query before it instead of starting another
     * one next to it.
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun start(
        scope: CoroutineScope,
        savedState: SavedStateHandle,
        ownWalletId: String? = null,
        initial: ListFilters = ListFilters()
    ) {
        this.ownWalletId = ownWalletId
        val kept = savedState.keptForm()
        change {
            it.copy(
                text = kept?.get("text").orEmpty(),
                filters = kept?.let { form -> ListFilters.fromForm(form) } ?: initial,
                day = currentDay()
            )
        }
        savedState.keepForm { query.value.filters.toForm() + ("text" to query.value.text) }
        scope.launch {
            query
                // Typing waits for a pause; the first load and clearing the search do not
                .debounce { if (it.isTyping) SEARCH_DEBOUNCE_MILLIS else 0L }
                .flatMapLatest(::find)
                .collect { result -> _state.update(result) }
        }
    }

    /** Emits what to change in the state, so that a failure ends this query but not the search. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun find(query: Query): Flow<(TransactionSearchState) -> TransactionSearchState> =
        flow<(TransactionSearchState) -> TransactionSearchState> {
            emitAll(
                filterFor(query).flatMapLatest { filter ->
                    combine(
                        listTransactions(filter, query.limit),
                        if (isNarrowed(query)) sumTransactions(filter) else flowOf(null),
                        categoryRepository.getAllCategoriesIncludingDeleted(),
                        walletRepository.getAllWallets(),
                        combine(tagRepository.observeTags(), debitCardRepository.getAllIncludingDeleted(), ::Pair)
                    ) { list, sums, categories, wallets, (tags, cards) -> found(list, sums, categories, wallets, tags, cards) }
                }
            )
        }.flowOn(background).catch { e ->
            Log.w(TAG, "Loading transactions failed", e)
            emit { it.copy(isLoading = false, error = e.toUiText(R.string.transactions_load_failed)) }
        }

    private fun found(
        list: TransactionList,
        sums: TransactionSums?,
        categories: List<Category>,
        wallets: List<Wallet>,
        tags: List<UsedTag>,
        cards: List<DebitCard>
    ): (TransactionSearchState) -> TransactionSearchState = {
        it.copy(
            days = list.days,
            unit = list.unit,
            hasMore = list.hasMore,
            sums = sums,
            categories = categories,
            wallets = wallets,
            tags = tags,
            debitCards = if (ownWalletId == null) cards else cards.filter { card -> card.walletId == ownWalletId },
            today = now(),
            isLoading = false,
            error = null
        )
    }

    private suspend fun filterFor(query: Query): Flow<TransactionFilter> =
        combine(
            categoryRepository.getAllCategoriesIncludingDeleted(), getPeriods.observe(), spellingsOf(query.filters.tag)
        ) { categories, periods, spellings ->
            val filter = query.filters.toFilter(
                query.text.trim(), categories, categoryNames.inUse(), categoryNames.ofFees(), periods, now(), spellings
            )
            if (ownWalletId == null) filter else filter.copy(walletId = ownWalletId)
        }.distinctUntilChanged()

    private suspend fun spellingsOf(tag: String?): Flow<Set<String>> =
        if (tag == null) flowOf(emptySet()) else tagRepository.observeTags().map { tags -> tags.tagNamed(tag)?.spellings.orEmpty() }

    private fun isNarrowed(query: Query): Boolean = query.filters.count > 0 || query.text.isNotBlank()

    /** Everything found, also what has not been read for the screen yet. */
    suspend fun everything(): TransactionList = withContext(background) {
        listTransactions(filterFor(query.value).first()).first()
    }

    private fun change(change: (Query) -> Query) {
        query.update(change)
        _state.update { it.copy(text = query.value.text, filters = query.value.filters) }
    }

    fun onTextChanged(text: String) =
        change { it.copy(text = text, isTyping = text.isNotEmpty(), limit = PAGE_SIZE) }

    /** Once the user sets the filters, they say all there is: it is no longer about a number in a report. */
    fun onFiltersChanged(filters: ListFilters) =
        change { it.copy(filters = filters.copy(onlyInReports = false), isTyping = false, limit = PAGE_SIZE) }

    fun clear() = change { it.copy(text = "", filters = ListFilters(), isTyping = false, limit = PAGE_SIZE) }

    /** The end of the list came into view: read some more, if there is more. */
    fun loadMore() {
        val state = _state.value
        // The list on screen may still be the one for the previous limit
        if (state.hasMore && state.rows.transactionCount() >= query.value.limit) {
            change { it.copy(limit = it.limit + PAGE_SIZE, isTyping = false) }
        }
    }

    fun retry() {
        _state.update { it.copy(isLoading = true, error = null) }
        change { it.copy(attempt = it.attempt + 1, isTyping = false) }
    }

    /** The screen came to the front. Another day may have begun since the last time. */
    fun onShown() = change { it.copy(day = currentDay()) }

    private fun currentDay(): Pair<Long, String> = LocalDays.number(now()) to TimeZone.getDefault().id

    private companion object {
        const val TAG = "TransactionSearch"
        const val SEARCH_DEBOUNCE_MILLIS = 300L

        /** Far more than fit on a screen, and few enough to read quickly. */
        const val PAGE_SIZE = 200
    }
}

data class TransactionSearchState(
    val text: String = "",
    val filters: ListFilters = ListFilters(),
    /** What was found and has been read so far. */
    val days: List<TransactionDay> = emptyList(),
    /** What the totals of the days are in. */
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    /** There are older transactions that have not been read yet. */
    val hasMore: Boolean = false,
    /** What everything found adds up to. Null while nothing is searched for or filtered. */
    val sums: TransactionSums? = null,
    /** All of them, for choosing filters and for the names of those that are set. */
    val categories: List<Category> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    val tags: List<UsedTag> = emptyList(),
    /** With the deleted ones, in the list of one wallet only those that pay from it. */
    val debitCards: List<DebitCard> = emptyList(),
    /** Any moment of the current day. */
    val today: Long = 0L,
    val isLoading: Boolean = true,
    val error: UiText? = null
) {
    /** The search or a filter may be hiding transactions. */
    val isNarrowed: Boolean get() = filters.count > 0 || text.isNotBlank()

    /** What the category can be chosen from: those in use that fit the type, without the app's own. */
    val categoriesToChoose: List<Category>
        get() = categories.filter {
            !it.isDeleted && it.id !in SystemCategories.ids && (filters.type == null || it.type == filters.type)
        }

    /** Those the user can narrow the list to: one that is not used any more as well, and the chosen one in any case. */
    val debitCardsToChoose: List<DebitCard>
        get() {
            val there = wallets.map { it.id }.toSet()
            return debitCards.filter {
                it.id == filters.debitCardId || !it.isDeleted && it.walletId in there && (filters.walletId == null || it.walletId == filters.walletId)
            }
        }

    /** Without the days around them. It can be thousands, so they are only looked at one by one. */
    val rows: Sequence<ListedTransaction> get() = days.asSequence().flatMap { it.rows }
}
