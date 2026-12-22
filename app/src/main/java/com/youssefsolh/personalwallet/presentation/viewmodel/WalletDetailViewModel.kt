package com.youssefsolh.personalwallet.presentation.viewmodel

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WalletDetailViewModel @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val deleteWalletUseCase: com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase,
    private val csvExporter: CsvExporter
) : ViewModel() {

    private val _uiState = MutableStateFlow(WalletDetailUiState())
    val uiState: StateFlow<WalletDetailUiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    private val _filters = MutableStateFlow(TransactionFilters())
    private val walletIdFlow = MutableStateFlow<String?>(null)
    private val reloadTick = MutableStateFlow(0)

    init {
        observeTransactions()
        viewModelScope.launch {
            runCatching {
                categoryRepository.getAllCategories().collect { categories ->
                    _uiState.value = _uiState.value.copy(
                        categories = categories.filterNot {
                            it.id in com.youssefsolh.personalwallet.domain.model.SystemCategories.ids
                        }
                    )
                }
            }
        }
    }

    /**
     * One collector for the list. A new search, filter or wallet cancels the previous
     * query (flatMapLatest) instead of starting another collector next to it.
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun observeTransactions() {
        viewModelScope.launch {
            combine(
                walletIdFlow.filterNotNull(),
                _searchQuery.debounce(300),
                _filters,
                reloadTick
            ) { id, query, filters, _ -> Triple(id, query, filters) }
                .flatMapLatest { (id, query, filters) ->
                    flow {
                        emitAll(
                            transactionRepository.getTransactionsByWalletFiltered(
                                walletId = id,
                                type = filters.type,
                                categoryId = filters.categoryId,
                                startDate = filters.period.startMillis(System.currentTimeMillis()),
                                searchQuery = query.ifBlank { null }
                            ).map { id to it }
                        )
                    }.catch { e ->
                        _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
                    }
                }
                .collect { (id, transactions) ->
                    // The list re-emits after every change, so the balance shown stays current
                    val wallet = walletRepository.getWalletById(id) ?: _uiState.value.wallet
                    val symbol = wallet?.currencySymbol ?: ""
                    val rows = transactions.map { transaction ->
                        TransactionWithCategory(
                            transaction = transaction,
                            category = categoryRepository.getCategoryById(transaction.categoryId),
                            currentWalletId = id,
                            currencySymbol = symbol
                        )
                    }
                    _uiState.value = _uiState.value.copy(
                        wallet = wallet,
                        transactionsWithCategories = rows,
                        isLoading = false
                    )
                }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    fun onFilterTypeChanged(type: TransactionType?) {
        _filters.value = _filters.value.copy(type = type)
        _uiState.value = _uiState.value.copy(filterType = type)
    }

    fun onCategoryFilterChanged(categoryId: String?) {
        _filters.value = _filters.value.copy(categoryId = categoryId)
        _uiState.value = _uiState.value.copy(categoryFilterId = categoryId)
    }

    fun onPeriodChanged(period: TransactionPeriod) {
        _filters.value = _filters.value.copy(period = period)
        _uiState.value = _uiState.value.copy(period = period)
    }

    fun clearFilters() {
        _filters.value = TransactionFilters()
        _uiState.value = _uiState.value.copy(
            filterType = null,
            categoryFilterId = null,
            period = TransactionPeriod.ALL
        )
    }

    fun loadWallet(walletId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            try {
                val wallet = walletRepository.getWalletById(walletId)
                if (wallet != null) {
                    _uiState.value = _uiState.value.copy(wallet = wallet)
                    walletIdFlow.value = walletId
                    reloadTick.value++
                } else {
                    _uiState.value = _uiState.value.copy(isLoading = false, error = "Wallet not found")
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    /** Deletes the wallet being viewed; [onDeleted] runs once it is gone. */
    fun deleteWallet(onDeleted: () -> Unit) {
        val id = walletIdFlow.value ?: return
        viewModelScope.launch {
            deleteWalletUseCase(id).fold(
                onSuccess = { onDeleted() },
                onFailure = { e ->
                    _uiState.value = _uiState.value.copy(message = e.message ?: "Couldn't delete the wallet")
                }
            )
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            deleteTransactionUseCase(transaction).onSuccess {
                // Reload wallet to get updated balance
                uiState.value.wallet?.let { loadWallet(it.id) }
            }.onFailure { error ->
                // A refused delete is a message, not a screen-wide error
                _uiState.value = _uiState.value.copy(
                    message = error.message ?: "Failed to delete transaction"
                )
            }
        }
    }

    fun refresh() {
        uiState.value.wallet?.let { wallet ->
            loadWallet(wallet.id)
        }
    }

    fun exportToCsv(detailed: Boolean = false): Intent? {
        return try {
            val transactions = _uiState.value.transactionsWithCategories
            val walletName = _uiState.value.wallet?.name

            if (transactions.isEmpty()) {
                _uiState.value = _uiState.value.copy(
                    error = "No transactions to export"
                )
                return null
            }

            val result = if (detailed) {
                csvExporter.exportTransactionsToDetailedCsv(transactions, walletName, _uiState.value.wallet?.currency)
            } else {
                csvExporter.exportTransactionsToCsv(transactions, walletName)
            }

            result.fold(
                onSuccess = { uri ->
                    _uiState.value = _uiState.value.copy(
                        exportSuccess = "CSV exported successfully"
                    )
                    csvExporter.createShareIntent(uri)
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        error = "Export failed: ${error.message}"
                    )
                    null
                }
            )
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                error = "Export failed: ${e.message}"
            )
            null
        }
    }

    fun clearExportSuccess() {
        _uiState.value = _uiState.value.copy(exportSuccess = null)
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
}

data class TransactionWithCategory(
    val transaction: Transaction,
    val category: Category?,
    val currentWalletId: String,
    /** Symbol of the wallet being viewed; every amount below is in its currency. */
    val currencySymbol: String = ""
) {
    /** True when money comes into the wallet being viewed. */
    val isIncoming: Boolean
        get() = when (transaction.type) {
            TransactionType.INCOME -> true
            TransactionType.EXPENSE -> false
            TransactionType.TRANSFER -> transaction.toWalletId == currentWalletId
        }

    /** Amount in the viewed wallet's currency: an incoming transfer shows what was credited. */
    val amountInWallet: java.math.BigDecimal
        get() = if (transaction.type == TransactionType.TRANSFER && isIncoming) {
            transaction.destinationAmount ?: transaction.amount
        } else {
            transaction.amount
        }

    val displayAmount: String
        get() = (if (isIncoming) "+" else "-") + Wallet.formatAmountWithCurrency(amountInWallet, currencySymbol)

    val displayColor: Boolean
        get() = isIncoming
}

data class TransactionFilters(
    val type: TransactionType? = null,
    val categoryId: String? = null,
    val period: TransactionPeriod = TransactionPeriod.ALL
)

enum class TransactionPeriod(val label: String) {
    ALL("All time"),
    THIS_MONTH("This month"),
    LAST_30_DAYS("Last 30 days"),
    THIS_YEAR("This year");

    /** Start of the period in device local time, or null for no lower bound. */
    fun startMillis(now: Long): Long? {
        val calendar = java.util.Calendar.getInstance().apply { timeInMillis = now }
        fun startOfDay() = calendar.apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        return when (this) {
            ALL -> null
            THIS_MONTH -> startOfDay().apply { set(java.util.Calendar.DAY_OF_MONTH, 1) }.timeInMillis
            LAST_30_DAYS -> startOfDay().apply { add(java.util.Calendar.DAY_OF_YEAR, -29) }.timeInMillis
            THIS_YEAR -> startOfDay().apply { set(java.util.Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        }
    }
}

data class WalletDetailUiState(
    val wallet: Wallet? = null,
    val transactionsWithCategories: List<TransactionWithCategory> = emptyList(),
    val searchQuery: String = "",
    val filterType: TransactionType? = null,
    val categoryFilterId: String? = null,
    val period: TransactionPeriod = TransactionPeriod.ALL,
    val categories: List<Category> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val exportSuccess: String? = null,
    /** One-off message for a snackbar, e.g. a refused delete. */
    val message: String? = null
)
