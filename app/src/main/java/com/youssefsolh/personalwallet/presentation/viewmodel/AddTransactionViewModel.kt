package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * Add or edit an income, expense or transfer.
 *
 * The form's contents live here, so they survive the screen being rebuilt. In edit
 * mode the stored row is the starting point and only the fields on the form are
 * replaced, so debt flags, links and currency data survive the edit. For a transfer
 * the source wallet is the row's own `fromWalletId`, whichever wallet the screen was
 * opened from.
 */
@HiltViewModel
class AddTransactionViewModel @Inject constructor(
    private val addTransactionUseCase: AddTransactionUseCase,
    private val getCategoriesUseCase: GetCategoriesUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val getTransactionByIdUseCase: GetTransactionByIdUseCase,
    private val updateTransactionUseCase: UpdateTransactionUseCase,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddTransactionUiState())
    val uiState: StateFlow<AddTransactionUiState> = _uiState.asStateFlow()

    private val selectedType = MutableStateFlow(TransactionType.EXPENSE)
    private var started = false

    /** The row being edited, exactly as it was loaded. */
    private var stored: Transaction? = null

    /** Starts loading for the wallet the screen was opened from. Safe to call again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(openedFromWalletId: String, transactionId: String?) {
        if (started) return
        started = true
        _uiState.update {
            it.copy(
                recordId = transactionId ?: it.recordId,
                sourceWalletId = openedFromWalletId,
                isEditMode = transactionId != null,
                isLoading = transactionId != null
            )
        }

        viewModelScope.launch {
            selectedType
                .flatMapLatest { type -> categoriesFor(type) }
                .collect { categories -> _uiState.update { it.copy(categories = categories) } }
        }
        viewModelScope.launch {
            flow { emitAll(getAllWalletsUseCase()) }
                .catch { e -> _uiState.update { it.copy(loadError = e.toUiText(R.string.transaction_load_failed)) } }
                .collect { wallets -> _uiState.update { it.copy(allWallets = wallets) } }
        }
        if (transactionId != null) loadTransaction(transactionId) else restoreForm()
        savedState.keepForm {
            _uiState.value.takeUnless { it.isLoading || it.isSaved }?.let {
                mapOf(
                    "id" to it.recordId,
                    "type" to it.type.name,
                    "amount" to it.amount,
                    "description" to it.description,
                    "category" to it.categoryId,
                    "destination" to it.destinationWalletId,
                    "timestamp" to it.timestamp.toString()
                )
            }
        }
    }

    private fun restoreForm() {
        val form = savedState.keptForm() ?: return
        val type = form["type"]?.let { TransactionType.valueOf(it) } ?: return
        selectedType.value = type
        _uiState.update {
            it.copy(
                recordId = form["id"] ?: it.recordId,
                type = type,
                amount = form["amount"].orEmpty(),
                description = form["description"].orEmpty(),
                categoryId = form["category"],
                destinationWalletId = form["destination"],
                timestamp = form["timestamp"]?.toLongOrNull() ?: it.timestamp
            )
        }
    }

    /** A category made from this form, for the type it has. */
    fun onCategoryCreated(categoryId: String) = _uiState.update { it.copy(categoryId = categoryId, categoryError = null) }

    /** The categories the user can pick for [type]. Transfers have none. */
    private fun categoriesFor(type: TransactionType): Flow<List<Category>> =
        if (type == TransactionType.TRANSFER) {
            flowOf(emptyList())
        } else {
            flow { emitAll(getCategoriesUseCase(type)) }.catch { emit(emptyList()) }
        }

    private fun loadTransaction(transactionId: String) {
        viewModelScope.launch {
            try {
                val wallets = getAllWalletsUseCase().first()
                val transaction = getTransactionByIdUseCase(transactionId)
                    ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND)
                if (transaction.categoryId in SystemCategories.personDebtIds) {
                    throw DomainException(DomainError.TRANSACTION_BELONGS_TO_DEBT)
                }
                stored = transaction
                val source = when (transaction.type) {
                    TransactionType.INCOME -> transaction.toWalletId
                    TransactionType.EXPENSE, TransactionType.TRANSFER -> transaction.fromWalletId
                }
                val isTransfer = transaction.type == TransactionType.TRANSFER
                selectedType.value = transaction.type
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        allWallets = wallets,
                        type = transaction.type,
                        amount = MoneyFormatter.plain(transaction.amount, decimalsOf(wallets.find { it.id == source })),
                        description = transaction.userDescription,
                        categoryId = if (isTransfer) null else transaction.categoryId,
                        destinationWalletId = if (isTransfer) transaction.toWalletId else null,
                        timestamp = transaction.timestamp,
                        sourceWalletId = source ?: it.sourceWalletId,
                        isDebt = transaction.isDebt
                    )
                }
                restoreForm()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.transaction_load_failed)) }
            }
        }
    }

    private fun decimalsOf(wallet: Wallet?): Int = wallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT

    fun onTypeSelected(type: TransactionType) {
        if (type == _uiState.value.type) return
        selectedType.value = type
        // Categories belong to a type, so the choice does not carry over
        _uiState.update {
            it.copy(type = type, categoryId = null, categoryError = null, destinationError = null)
        }
    }

    fun onAmountChanged(amount: String) =
        _uiState.update { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    fun onDescriptionChanged(description: String) = _uiState.update {
        it.copy(
            description = description.cutTo(Limits.DESCRIPTION_LENGTH),
            descriptionError = lengthError(description, Limits.DESCRIPTION_LENGTH)
        )
    }

    fun onCategorySelected(category: Category) =
        _uiState.update { it.copy(categoryId = category.id, categoryError = null) }

    fun onDestinationSelected(wallet: Wallet) =
        _uiState.update { it.copy(destinationWalletId = wallet.id, destinationError = null) }

    /** [pickerMillis] is the value from a date picker: midnight UTC of the chosen day. */
    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(timestamp = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.timestamp))
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Checks the form and saves it. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isSaving || state.isSaved || state.isLoading) return

        val type = state.type
        val isTransfer = type == TransactionType.TRANSFER
        val decimals = decimalsOf(state.sourceWallet)
        val parsedAmount = readAmount(state.amount, decimals, stored?.amount)
        val amountError = (parsedAmount as? MoneyParser.Result.Error)?.toUiText(decimals)
        val description = state.description.trim().cutTo(Limits.DESCRIPTION_LENGTH)
        // A debt is found again by its description, so it needs one
        val keepsDebt = state.isDebt && isTransfer
        val descriptionError = if (keepsDebt && description.isEmpty()) uiText(R.string.error_description_required) else null
        val chosenCategoryId = state.categoryId
        val categoryError = if (!isTransfer && chosenCategoryId == null) uiText(R.string.error_category_required) else null
        val sourceWalletId = state.sourceWalletId
        val destinationWalletId = state.destinationWalletId
        val destinationError = when {
            !isTransfer -> null
            destinationWalletId == null -> uiText(R.string.error_destination_required)
            destinationWalletId == sourceWalletId -> uiText(R.string.error_destination_same)
            else -> null
        }

        val hasError = amountError != null || descriptionError != null || categoryError != null || destinationError != null
        if (hasError || parsedAmount !is MoneyParser.Result.Ok || sourceWalletId == null) {
            _uiState.update {
                it.copy(
                    amountError = amountError,
                    descriptionError = descriptionError,
                    categoryError = categoryError,
                    destinationError = destinationError
                )
            }
            return
        }

        val existing = stored
        val categoryId = if (isTransfer) {
            // A settlement stays a settlement
            existing?.categoryId?.takeIf { it == SystemCategories.SETTLEMENT } ?: SystemCategories.TRANSFER
        } else {
            chosenCategoryId ?: return
        }
        val fromWalletId = if (type == TransactionType.INCOME) null else sourceWalletId
        val toWalletId = when (type) {
            TransactionType.INCOME -> sourceWalletId
            TransactionType.TRANSFER -> destinationWalletId
            TransactionType.EXPENSE -> null
        }

        _uiState.update {
            it.copy(isSaving = true, amountError = null, descriptionError = null, categoryError = null, destinationError = null)
        }
        viewModelScope.launch {
            val result = if (existing == null) {
                addTransactionUseCase(
                    Transaction(
                        id = state.recordId,
                        amount = parsedAmount.value,
                        type = type,
                        description = description,
                        categoryId = categoryId,
                        fromWalletId = fromWalletId,
                        toWalletId = toWalletId,
                        timestamp = state.timestamp
                    )
                )
            } else {
                val edited = existing.copy(
                    amount = parsedAmount.value,
                    type = type,
                    description = description,
                    categoryId = categoryId,
                    fromWalletId = fromWalletId,
                    toWalletId = toWalletId,
                    timestamp = state.timestamp,
                    // A debt is a transfer; it stops being one if the type changes
                    isDebt = existing.isDebt && isTransfer,
                    destinationAmount = if (isTransfer) existing.destinationAmount else null
                )
                updateTransactionUseCase(existing, edited)
            }
            result.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isSaved = true) } },
                onFailure = { e ->
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.transaction_save_failed)) }
                }
            )
        }
    }
}

data class AddTransactionUiState(
    /** The id of the transaction, also while it is new and not saved yet: its photos are kept under it. */
    val recordId: String = UUID.randomUUID().toString(),
    val isEditMode: Boolean = false,
    val type: TransactionType = TransactionType.EXPENSE,
    /** The amount as plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    val description: String = "",
    val categoryId: String? = null,
    /** Where a transfer goes. */
    val destinationWalletId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    /** The categories that can be chosen for [type]. */
    val categories: List<Category> = emptyList(),
    val allWallets: List<Wallet> = emptyList(),
    /** The wallet money comes from (or goes into, for income). */
    val sourceWalletId: String? = null,
    /** The transaction being edited is a debt. */
    val isDebt: Boolean = false,
    val amountError: UiText? = null,
    val descriptionError: UiText? = null,
    val categoryError: UiText? = null,
    val destinationError: UiText? = null,
    /** Loading the transaction to edit. */
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The transaction to edit could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    /** One-off message for a snackbar, e.g. a refused save. */
    val message: UiText? = null
) {
    val sourceWallet: Wallet? get() = allWallets.find { it.id == sourceWalletId }
    val otherWallets: List<Wallet> get() = allWallets.filter { it.id != sourceWalletId }
    val destinationWallet: Wallet? get() = otherWallets.find { it.id == destinationWalletId }

    /** Null when nothing is chosen, or when the stored category is not one the user can pick. */
    val selectedCategory: Category? get() = categories.find { it.id == categoryId }

    /** A debt needs a description; anything else can do without. */
    val descriptionRequired: Boolean get() = isDebt && type == TransactionType.TRANSFER
}
