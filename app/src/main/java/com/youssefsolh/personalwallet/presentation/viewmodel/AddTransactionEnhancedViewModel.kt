package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * Add or edit an income, expense or transfer.
 *
 * In edit mode the stored row is the starting point and only the fields on the form
 * are replaced, so debt flags, links and currency data survive the edit. For a
 * transfer the source wallet is the row's own `fromWalletId`, whichever wallet the
 * screen was opened from.
 */
@HiltViewModel
class AddTransactionEnhancedViewModel @Inject constructor(
    private val addTransactionUseCase: AddTransactionUseCase,
    private val getCategoriesUseCase: GetCategoriesUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val getTransactionByIdUseCase: GetTransactionByIdUseCase,
    private val updateTransactionUseCase: UpdateTransactionUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddTransactionEnhancedUiState())
    val uiState: StateFlow<AddTransactionEnhancedUiState> = _uiState.asStateFlow()

    private val selectedType = MutableStateFlow(TransactionType.EXPENSE)
    private var started = false
    private var walletsJob: Job? = null

    /** Starts loading for the wallet the screen was opened from. Safe to call again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(openedFromWalletId: String, transactionId: String?) {
        if (started) return
        started = true
        _uiState.value = _uiState.value.copy(sourceWalletId = openedFromWalletId)

        viewModelScope.launch {
            selectedType
                .flatMapLatest { type ->
                    if (type == TransactionType.TRANSFER) flowOf(emptyList()) else getCategoriesUseCase(type)
                }
                .collectLatest { categories -> _uiState.value = _uiState.value.copy(categories = categories) }
        }

        walletsJob = viewModelScope.launch {
            try {
                getAllWalletsUseCase().collect { wallets ->
                    _uiState.value = _uiState.value.copy(allWallets = wallets)
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(error = e.message)
            }
        }

        if (transactionId != null) loadTransaction(transactionId)
    }

    fun onTypeSelected(type: TransactionType) {
        selectedType.value = type
    }

    private fun loadTransaction(transactionId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val transaction = getTransactionByIdUseCase(transactionId)
                    ?: throw IllegalStateException("This transaction no longer exists")
                val source = when (transaction.type) {
                    TransactionType.INCOME -> transaction.toWalletId
                    TransactionType.EXPENSE, TransactionType.TRANSFER -> transaction.fromWalletId
                }
                selectedType.value = transaction.type
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    transaction = transaction,
                    sourceWalletId = source ?: _uiState.value.sourceWalletId
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message ?: "Failed to load transaction")
            }
        }
    }

    /**
     * Validates the form and saves it. Field errors are reported in [AddTransactionEnhancedUiState.fieldErrors].
     */
    fun save(
        amountText: String,
        description: String,
        type: TransactionType,
        category: Category?,
        toWalletId: String?,
        timestamp: Long
    ) {
        val errors = mutableMapOf<Field, String>()
        val amount = when (val parsed = MoneyParser.parse(amountText)) {
            is MoneyParser.Result.Ok -> parsed.value
            is MoneyParser.Result.Error -> { errors[Field.AMOUNT] = parsed.message; null }
        }
        val trimmed = description.trim()
        when {
            trimmed.isEmpty() -> errors[Field.DESCRIPTION] = "Description is required"
            trimmed.length < 2 -> errors[Field.DESCRIPTION] = "Description must be at least 2 characters"
        }
        if (type != TransactionType.TRANSFER && category == null) errors[Field.CATEGORY] = "Choose a category"
        val sourceWalletId = _uiState.value.sourceWalletId
        if (type == TransactionType.TRANSFER) {
            when {
                toWalletId == null -> errors[Field.DESTINATION] = "Choose the wallet to transfer to"
                toWalletId == sourceWalletId -> errors[Field.DESTINATION] = "Choose a different wallet"
            }
        }
        _uiState.value = _uiState.value.copy(fieldErrors = errors, error = null)
        if (errors.isNotEmpty() || amount == null || sourceWalletId == null) return

        val categoryId = if (type == TransactionType.TRANSFER) {
            // Keep the settlement category on settlements
            _uiState.value.transaction?.categoryId?.takeIf { it == SystemCategories.SETTLEMENT } ?: SystemCategories.TRANSFER
        } else {
            category!!.id
        }
        val fromWalletId = if (type == TransactionType.INCOME) null else sourceWalletId
        val destination = when (type) {
            TransactionType.INCOME -> sourceWalletId
            TransactionType.TRANSFER -> toWalletId
            TransactionType.EXPENSE -> null
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val stored = _uiState.value.transaction
            val result = if (stored == null) {
                addTransactionUseCase(
                    Transaction(
                        id = UUID.randomUUID().toString(),
                        amount = amount,
                        type = type,
                        description = trimmed,
                        categoryId = categoryId,
                        fromWalletId = fromWalletId,
                        toWalletId = destination,
                        timestamp = timestamp
                    )
                )
            } else {
                val edited = stored.copy(
                    amount = amount,
                    type = type,
                    description = trimmed,
                    categoryId = categoryId,
                    fromWalletId = fromWalletId,
                    toWalletId = destination,
                    timestamp = timestamp,
                    // A debt is a transfer; it stops being one if the type changes
                    isDebt = stored.isDebt && type == TransactionType.TRANSFER,
                    destinationAmount = if (type == TransactionType.TRANSFER) stored.destinationAmount else null
                )
                updateTransactionUseCase(stored, edited)
            }
            _uiState.value = result.fold(
                onSuccess = { _uiState.value.copy(isLoading = false, isSuccess = true) },
                onFailure = { e -> _uiState.value.copy(isLoading = false, error = e.message ?: "Failed to save transaction") }
            )
        }
    }

    enum class Field { AMOUNT, DESCRIPTION, CATEGORY, DESTINATION }
}

data class AddTransactionEnhancedUiState(
    val categories: List<Category> = emptyList(),
    val allWallets: List<Wallet> = emptyList(),
    /** The wallet money comes from (or goes into, for income). */
    val sourceWalletId: String? = null,
    val transaction: Transaction? = null,
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null,
    val fieldErrors: Map<AddTransactionEnhancedViewModel.Field, String> = emptyMap()
) {
    val sourceWallet: Wallet? get() = allWallets.find { it.id == sourceWalletId }
    val otherWallets: List<Wallet> get() = allWallets.filter { it.id != sourceWalletId }
}
