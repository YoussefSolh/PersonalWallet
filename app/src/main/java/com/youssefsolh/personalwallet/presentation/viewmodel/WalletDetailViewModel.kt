package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

/**
 * One wallet with its transactions, which can be searched and filtered.
 *
 * The wallet, its transactions and the categories are all observed, so the balance and
 * the list follow every change (a new transaction, an edit, a delete) without a reload.
 */
@HiltViewModel
class WalletDetailViewModel @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val undoDeleteTransactionUseCase: UndoDeleteTransactionUseCase,
    private val deleteWalletUseCase: DeleteWalletUseCase,
    private val csvExporter: CsvExporter,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(WalletDetailUiState())
    val uiState: StateFlow<WalletDetailUiState> = _uiState.asStateFlow()

    private val walletId = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val filters = MutableStateFlow(TransactionFilters())
    private val limit = MutableStateFlow(PAGE_SIZE)
    private val reload = MutableStateFlow(0)

    /** True while this screen deletes its own wallet, so the wallet disappearing is not reported as an error. */
    private var deletingWallet = false

    init {
        restoreFilters()
        savedState.keepForm {
            mapOf(
                "query" to searchQuery.value,
                "type" to filters.value.type?.name,
                "category" to filters.value.categoryId,
                "period" to filters.value.period.name
            )
        }
        observeWallet()
    }

    private fun restoreFilters() {
        val kept = savedState.keptForm() ?: return
        onSearchQueryChanged(kept["query"].orEmpty())
        setFilters(
            TransactionFilters(
                type = kept["type"]?.let { TransactionType.valueOf(it) },
                categoryId = kept["category"],
                period = kept["period"]?.let { TransactionPeriod.valueOf(it) } ?: TransactionPeriod.ALL
            )
        )
    }

    /** Starts showing the wallet. Calling it again with the same id changes nothing. */
    fun loadWallet(id: String) {
        walletId.value = id
    }

    /**
     * One collector for everything on the screen. A new search, filter or wallet cancels
     * the previous query (flatMapLatest) instead of starting another one next to it.
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun observeWallet() {
        viewModelScope.launch {
            combine(
                walletId.filterNotNull(),
                // Typing waits for a pause; the first load and clearing the search do not
                searchQuery.debounce { query -> if (query.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
                filters,
                limit,
                reload
            ) { id, query, activeFilters, limit, _ -> Request(id, query.trim(), activeFilters, limit) }
                .flatMapLatest { request -> load(request) }
                .collect { loaded -> show(loaded) }
        }
    }

    private fun load(request: Request): Flow<Loaded> = flow<Loaded> {
        emitAll(
            combine(
                transactionRepository.getTransactionsByWalletFiltered(
                    walletId = request.walletId,
                    type = request.filters.type,
                    categoryId = request.filters.categoryId,
                    startDate = request.filters.period.startMillis(System.currentTimeMillis()),
                    searchQuery = request.query.ifEmpty { null },
                    limit = request.limit
                ),
                categoryRepository.getAllCategoriesIncludingDeleted(),
                walletRepository.getAllWallets()
            ) { transactions, categories, wallets ->
                Loaded.Data(request, transactions, categories, wallets)
            }
        )
    }.catch { e -> emit(Loaded.Failed(e)) }

    private fun show(loaded: Loaded) {
        when (loaded) {
            is Loaded.Failed -> _uiState.update {
                it.copy(isLoading = false, error = loaded.cause.toUiText(R.string.wallet_load_failed))
            }

            is Loaded.Data -> {
                val wallet = loaded.wallets.firstOrNull { it.id == loaded.request.walletId }
                if (wallet == null) {
                    if (!deletingWallet) {
                        _uiState.update {
                            it.copy(
                                wallet = null,
                                transactions = emptyList(),
                                isLoading = false,
                                error = uiText(R.string.error_wallet_not_found)
                            )
                        }
                    }
                    return
                }
                val rows = loaded.rows(wallet)
                _uiState.update {
                    it.copy(
                        wallet = wallet,
                        transactions = rows,
                        hasMore = loaded.request.limit?.let { limit -> rows.size >= limit } ?: false,
                        categories = loaded.categories.filterNot { category ->
                            category.isDeleted || category.id in SystemCategories.ids
                        },
                        isLoading = false,
                        error = null
                    )
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onFilterTypeChanged(type: TransactionType?) = setFilters(filters.value.copy(type = type))

    fun onCategoryFilterChanged(categoryId: String?) = setFilters(filters.value.copy(categoryId = categoryId))

    fun onPeriodChanged(period: TransactionPeriod) = setFilters(filters.value.copy(period = period))

    fun clearFilters() = setFilters(TransactionFilters())

    fun clearSearchAndFilters() {
        onSearchQueryChanged("")
        clearFilters()
    }

    private fun setFilters(newFilters: TransactionFilters) {
        filters.value = newFilters
        _uiState.update {
            it.copy(
                filterType = newFilters.type,
                categoryFilterId = newFilters.categoryId,
                period = newFilters.period
            )
        }
    }

    /** The end of the list came into view: read some more, if there is more. */
    fun loadMore() {
        // The list on screen may still be the one for the previous limit
        if (_uiState.value.hasMore && _uiState.value.transactions.size >= limit.value) {
            limit.update { it + PAGE_SIZE }
        }
    }

    /** Runs the query again, after a failed load. */
    fun refresh() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        reload.update { it + 1 }
    }

    /** Deletes the wallet being viewed. [WalletDetailUiState.walletDeleted] turns true once it is gone. */
    fun deleteWallet() {
        val id = walletId.value ?: return
        if (deletingWallet) return
        deletingWallet = true
        viewModelScope.launch {
            deleteWalletUseCase(id).fold(
                onSuccess = { _uiState.update { it.copy(walletDeleted = true) } },
                onFailure = { e ->
                    deletingWallet = false
                    _uiState.update { it.copy(message = e.toUiText(R.string.wallet_delete_failed)) }
                    // Pick up whatever state the wallet is in now
                    reload.update { it + 1 }
                }
            )
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            // The list and the balance update themselves once the row is gone
            deleteTransactionUseCase(transaction).fold(
                onSuccess = { deleted ->
                    _uiState.update { it.copy(message = uiText(R.string.transaction_deleted), undoableDeletion = deleted) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(message = e.toUiText(R.string.transaction_delete_failed)) }
                }
            )
        }
    }

    /** Brings a deleted transaction back. */
    fun undoDelete(deletion: DeletedTransaction) {
        viewModelScope.launch {
            undoDeleteTransactionUseCase(deletion).onFailure { e ->
                _uiState.update { it.copy(message = e.toUiText(R.string.transaction_undo_failed)) }
            }
        }
    }

    /**
     * Writes the transactions that match the search and filters, also those not loaded yet,
     * to a CSV file. The file's address appears in [WalletDetailUiState.exportedFile] for
     * the screen to share.
     */
    fun exportCsv(detailed: Boolean) {
        val state = _uiState.value
        val wallet = state.wallet ?: return
        if (state.isExporting) return
        if (state.transactions.isEmpty()) {
            _uiState.update { it.copy(message = uiText(R.string.export_nothing)) }
            return
        }
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            val rows = if (state.hasMore) allRows(wallet) else state.transactions
            if (rows == null) {
                // Better no file than one that silently lacks the older half
                _uiState.update { it.copy(isExporting = false, message = uiText(R.string.export_failed)) }
                return@launch
            }
            csvExporter.export(rows, wallet.name, wallet.currency, detailed).fold(
                onSuccess = { uri -> _uiState.update { it.copy(isExporting = false, exportedFile = uri) } },
                onFailure = {
                    _uiState.update { it.copy(isExporting = false, message = uiText(R.string.export_failed)) }
                }
            )
        }
    }

    private suspend fun allRows(wallet: Wallet): List<TransactionWithCategory>? {
        val request = Request(wallet.id, searchQuery.value.trim(), filters.value, limit = null)
        return (load(request).first() as? Loaded.Data)?.rows(wallet)
    }

    fun onExportShared() = _uiState.update { it.copy(exportedFile = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null, undoableDeletion = null) }

    /** [limit] is how many transactions to read at most; null for all of them. */
    private data class Request(
        val walletId: String,
        val query: String,
        val filters: TransactionFilters,
        val limit: Int?
    )

    private sealed interface Loaded {
        data class Data(
            val request: Request,
            val transactions: List<Transaction>,
            val categories: List<Category>,
            val wallets: List<Wallet>
        ) : Loaded {
            fun rows(wallet: Wallet): List<TransactionWithCategory> {
                val categoriesById = categories.associateBy { it.id }
                val walletNames = wallets.associate { it.id to it.name }
                return transactions.map { transaction ->
                    val otherWalletId = when {
                        transaction.type != TransactionType.TRANSFER -> null
                        transaction.toWalletId == wallet.id -> transaction.fromWalletId
                        else -> transaction.toWalletId
                    }
                    TransactionWithCategory(
                        transaction = transaction,
                        category = categoriesById[transaction.categoryId],
                        currentWalletId = wallet.id,
                        currencySymbol = wallet.currencySymbol,
                        otherWalletName = otherWalletId?.let { walletNames[it] }
                    )
                }
            }
        }

        data class Failed(val cause: Throwable) : Loaded
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MILLIS = 300L

        /** Far more than fit on a screen, and few enough to read quickly. */
        const val PAGE_SIZE = 200
    }
}

data class TransactionFilters(
    val type: TransactionType? = null,
    val categoryId: String? = null,
    val period: TransactionPeriod = TransactionPeriod.ALL
)

enum class TransactionPeriod {
    ALL,
    THIS_MONTH,
    LAST_30_DAYS,
    THIS_YEAR;

    /** Start of the period in device local time, or null for no lower bound. */
    fun startMillis(now: Long): Long? {
        val calendar = Calendar.getInstance().apply { timeInMillis = now }
        // The date first, then midnight: counting days back from a midnight that the
        // clocks skipped (it happens in some time zones) would be an hour off
        when (this) {
            ALL -> return null
            THIS_MONTH -> calendar.set(Calendar.DAY_OF_MONTH, 1)
            LAST_30_DAYS -> calendar.add(Calendar.DAY_OF_YEAR, -29)
            THIS_YEAR -> calendar.set(Calendar.DAY_OF_YEAR, 1)
        }
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}

data class WalletDetailUiState(
    val wallet: Wallet? = null,
    /** The wallet's transactions that match the search and filters, newest first. */
    val transactions: List<TransactionWithCategory> = emptyList(),
    /** True when there are older transactions that have not been read yet. */
    val hasMore: Boolean = false,
    val searchQuery: String = "",
    val filterType: TransactionType? = null,
    val categoryFilterId: String? = null,
    val period: TransactionPeriod = TransactionPeriod.ALL,
    /** The categories that can be filtered on. */
    val categories: List<Category> = emptyList(),
    val isLoading: Boolean = true,
    /** The wallet could not be loaded or no longer exists; shown instead of the list. */
    val error: UiText? = null,
    /** One-off message for a snackbar, e.g. a refused delete. */
    val message: UiText? = null,
    /** Comes with the message that a transaction was deleted, for its Undo button. */
    val undoableDeletion: DeletedTransaction? = null,
    val isExporting: Boolean = false,
    /** A CSV file that is ready to be shared. */
    val exportedFile: Uri? = null,
    /** The wallet was deleted from this screen, which should now close. */
    val walletDeleted: Boolean = false
) {
    val activeFilterCount: Int
        get() = listOf(filterType != null, categoryFilterId != null, period != TransactionPeriod.ALL).count { it }

    /** True when the search or a filter may be hiding transactions. */
    val isNarrowed: Boolean get() = activeFilterCount > 0 || searchQuery.isNotBlank()
}
