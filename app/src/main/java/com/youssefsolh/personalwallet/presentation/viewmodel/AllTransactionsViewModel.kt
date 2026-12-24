package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The transactions of all wallets in one list, which can be searched and narrowed to one type. */
@HiltViewModel
class AllTransactionsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val walletRepository: WalletRepository,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AllTransactionsUiState())
    val uiState: StateFlow<AllTransactionsUiState> = _uiState.asStateFlow()

    private val query = MutableStateFlow("")
    private val type = MutableStateFlow<TransactionType?>(null)
    private val limit = MutableStateFlow(PAGE_SIZE)
    private val reload = MutableStateFlow(0)

    init {
        savedState.keptForm()?.let { kept ->
            onQueryChanged(kept["query"].orEmpty())
            onTypeSelected(kept["type"]?.let { TransactionType.valueOf(it) })
        }
        savedState.keepForm { mapOf("query" to query.value, "type" to type.value?.name) }
        observe()
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun observe() {
        viewModelScope.launch {
            combine(
                query.debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
                type,
                limit,
                reload
            ) { query, type, limit, _ -> Triple(query.trim(), type, limit) }
                .flatMapLatest { (query, type, limit) -> load(query, type, limit) }
                .collect { change -> _uiState.update(change) }
        }
    }

    /** Emits what to change on the screen, so that a failure ends this query but not the collector. */
    private fun load(query: String, type: TransactionType?, limit: Int): Flow<(AllTransactionsUiState) -> AllTransactionsUiState> =
        flow<(AllTransactionsUiState) -> AllTransactionsUiState> {
            emitAll(
                combine(
                    transactionRepository.search(type = type, searchQuery = query.ifEmpty { null }, limit = limit),
                    categoryRepository.getAllCategoriesIncludingDeleted(),
                    walletRepository.getAllWallets()
                ) { transactions, categories, wallets ->
                    loaded(toRows(transactions, categories, wallets), hasMore = transactions.size >= limit)
                }
            )
        }.catch { e ->
            Log.w(TAG, "Loading transactions failed", e)
            emit { it.copy(isLoading = false, loadError = e.toUiText(R.string.transactions_load_failed)) }
        }

    private fun loaded(rows: List<AllTransactionsRow>, hasMore: Boolean): (AllTransactionsUiState) -> AllTransactionsUiState =
        { state -> state.copy(rows = rows, hasMore = hasMore, isLoading = false, loadError = null) }

    private fun toRows(transactions: List<Transaction>, categories: List<Category>, wallets: List<Wallet>): List<AllTransactionsRow> {
        val categoriesById = categories.associateBy { it.id }
        val walletsById = wallets.associateBy { it.id }
        return transactions.map { transaction ->
            // Seen from the wallet the money left, or the one it reached if there is no such wallet
            val own = if (transaction.type == TransactionType.INCOME) {
                transaction.toWalletId
            } else {
                transaction.fromWalletId?.takeIf { it in walletsById || transaction.toWalletId !in walletsById }
                    ?: transaction.toWalletId
            }
            val other = if (own == transaction.fromWalletId) transaction.toWalletId else transaction.fromWalletId
            val wallet = walletsById[own]
            AllTransactionsRow(
                item = TransactionWithCategory(
                    transaction = transaction,
                    category = categoriesById[transaction.categoryId],
                    currentWalletId = own.orEmpty(),
                    // Both wallets are gone, so what is left is the currency the row was made in
                    unit = wallet?.unit ?: MoneyUnit.ofCode(transaction.originalCurrency),
                    otherWalletName = other?.let { walletsById[it]?.name }
                ),
                walletName = wallet?.name
            )
        }
    }

    fun onQueryChanged(value: String) {
        query.value = value
        _uiState.update { it.copy(query = value) }
    }

    fun onTypeSelected(value: TransactionType?) {
        type.value = value
        _uiState.update { it.copy(type = value) }
    }

    /** The end of the list came into view: read some more, if there is more. */
    fun loadMore() {
        val state = _uiState.value
        if (state.hasMore && state.rows.size >= limit.value) limit.update { it + PAGE_SIZE }
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        reload.update { it + 1 }
    }

    private companion object {
        const val TAG = "AllTransactionsViewModel"
        const val SEARCH_DEBOUNCE_MILLIS = 300L
        const val PAGE_SIZE = 200
    }
}

data class AllTransactionsRow(
    val item: TransactionWithCategory,
    /** Null when the wallet was deleted. */
    val walletName: String?
)

data class AllTransactionsUiState(
    val rows: List<AllTransactionsRow> = emptyList(),
    val query: String = "",
    val type: TransactionType? = null,
    val hasMore: Boolean = false,
    val isLoading: Boolean = true,
    val loadError: UiText? = null
)
