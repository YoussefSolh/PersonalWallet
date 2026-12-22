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
    private val csvExporter: CsvExporter
) : ViewModel() {

    private val _uiState = MutableStateFlow(WalletDetailUiState())
    val uiState: StateFlow<WalletDetailUiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    private val _filterType = MutableStateFlow<TransactionType?>(null)
    private val walletIdFlow = MutableStateFlow<String?>(null)
    private val reloadTick = MutableStateFlow(0)

    init {
        observeTransactions()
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
                _filterType,
                reloadTick
            ) { id, query, type, _ -> Triple(id, query, type) }
                .flatMapLatest { (id, query, type) ->
                    flow {
                        emitAll(
                            transactionRepository.getTransactionsByWalletFiltered(
                                walletId = id,
                                type = type,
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
        _filterType.value = type
        _uiState.value = _uiState.value.copy(filterType = type)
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

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            deleteTransactionUseCase(transaction).onSuccess {
                // Reload wallet to get updated balance
                uiState.value.wallet?.let { loadWallet(it.id) }
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    error = error.message ?: "Failed to delete transaction"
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

data class WalletDetailUiState(
    val wallet: Wallet? = null,
    val transactionsWithCategories: List<TransactionWithCategory> = emptyList(),
    val searchQuery: String = "",
    val filterType: TransactionType? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val exportSuccess: String? = null
)
