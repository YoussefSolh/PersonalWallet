package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.presentation.fee.readFee
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/**
 * Moves money between two of the user's wallets, optionally as a debt to settle later.
 *
 * Between wallets in different currencies the amount received follows the saved rates
 * until the user types what actually arrived.
 */
@HiltViewModel
class TransferViewModel @Inject constructor(
    private val addTransactionUseCase: AddTransactionUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val currencyRepository: CurrencyRepository,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(TransferUiState())
    val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isSaved }?.let {
            mapOf(
                "from" to it.fromWalletId,
                "to" to it.toWalletId,
                "amount" to it.amount,
                "received" to it.receivedInput,
                "fee" to it.fee,
                "description" to it.description,
                "debt" to it.isDebt.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /** Starts loading, with [fromWalletId] chosen as the source when one is given. Safe to call again. */
    fun start(fromWalletId: String?) {
        if (started) return
        started = true
        form.filledIn { _uiState.update { it.copy(fromWalletId = fromWalletId) } }
        form.kept()?.let { kept ->
            _uiState.update {
                it.copy(
                    fromWalletId = kept["from"],
                    toWalletId = kept["to"],
                    amount = kept["amount"].orEmpty(),
                    receivedInput = kept["received"],
                    fee = kept["fee"].orEmpty(),
                    description = kept["description"].orEmpty(),
                    isDebt = kept["debt"].toBoolean()
                )
            }
        }
        viewModelScope.launch {
            flow {
                emitAll(
                    combine(getAllWalletsUseCase(), currencyRepository.getAllCurrencies()) { wallets, currencies ->
                        wallets to currencies
                    }
                )
            }
                .catch { e -> _uiState.update { it.copy(isLoading = false, loadError = e.toUiText()) } }
                .collect { (wallets, currencies) ->
                    _uiState.update { it.copy(wallets = wallets.forTransfers(), currencies = currencies, isLoading = false) }
                }
        }
    }

    fun onFromWalletSelected(wallet: Wallet) = _uiState.update {
        // Choosing the destination as the source swaps the two
        val destination = if (wallet.id == it.toWalletId) it.fromWalletId else it.toWalletId
        it.copy(
            fromWalletId = wallet.id,
            toWalletId = destination,
            receivedInput = null,
            fromError = null,
            receivedError = null
        )
    }

    fun onToWalletSelected(wallet: Wallet) = _uiState.update {
        it.copy(toWalletId = wallet.id, receivedInput = null, toError = null, receivedError = null)
    }

    fun onAmountChanged(amount: String) =
        _uiState.update { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    /** What actually arrived in the destination wallet, when it differs from the saved rate. */
    fun onReceivedChanged(text: String) =
        _uiState.update { it.copy(receivedInput = MoneyParser.shorten(text), receivedError = null) }

    fun onFeeChanged(text: String) = _uiState.update { it.copy(fee = MoneyParser.shorten(text), feeError = null) }

    fun onDescriptionChanged(description: String) = _uiState.update {
        it.copy(
            description = description.cutTo(Limits.DESCRIPTION_LENGTH),
            descriptionError = lengthError(description, Limits.DESCRIPTION_LENGTH)
        )
    }

    fun onDebtToggled(isDebt: Boolean) = _uiState.update { it.copy(isDebt = isDebt, descriptionError = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Checks the form and makes the transfer. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isSaving || state.isSaved || state.isLoading) return

        val from = state.fromWallet
        val to = state.toWallet
        val amount = MoneyParser.parsePlain(state.amount, state.sentDecimals)
        val amountError = (amount as? MoneyParser.Result.Error)?.toUiText(state.sentDecimals)
        val received = if (state.isCrossCurrency) MoneyParser.parsePlain(state.received, state.receivedDecimals) else null
        val receivedError = when {
            received !is MoneyParser.Result.Error -> null
            // Nothing to convert yet; the amount's own error says what is missing
            state.receivedInput == null && amountError != null -> null
            else -> received.toUiText(state.receivedDecimals)
        }
        val fee = readFee(state.fee, from)
        val feeError = (fee as? MoneyParser.Result.Error)?.toUiText(state.sentDecimals)
        val description = state.description.trim().cutTo(Limits.DESCRIPTION_LENGTH)
        // A debt is found again by its description, so it needs one
        val descriptionError = if (state.isDebt && description.isEmpty()) uiText(R.string.error_description_required) else null
        val fromError = if (from == null) uiText(R.string.error_source_required) else null
        val toError = if (to == null) uiText(R.string.error_destination_required) else null

        val hasError = fromError != null || toError != null || amountError != null ||
            receivedError != null || feeError != null || descriptionError != null
        if (hasError || from == null || to == null || amount !is MoneyParser.Result.Ok) {
            _uiState.update {
                it.copy(
                    fromError = fromError,
                    toError = toError,
                    amountError = amountError,
                    receivedError = receivedError,
                    feeError = feeError,
                    descriptionError = descriptionError
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSaving = true,
                fromError = null,
                toError = null,
                amountError = null,
                receivedError = null,
                feeError = null,
                descriptionError = null
            )
        }
        val transfer = Transaction(
            id = UUID.randomUUID().toString(),
            amount = amount.value,
            type = TransactionType.TRANSFER,
            description = description,
            categoryId = SystemCategories.TRANSFER,
            fromWalletId = from.id,
            toWalletId = to.id,
            isDebt = state.isDebt,
            debtSettled = false,
            // Only a transfer between currencies carries its own received amount
            destinationAmount = (received as? MoneyParser.Result.Ok)?.value
        )
        val cost = (fee as? MoneyParser.Result.Ok)?.value?.takeIf { it.signum() > 0 }
        viewModelScope.launch {
            addTransactionUseCase(transfer, fee = cost).fold(
                onSuccess = {
                    savedEntries.announce(savedEntryText(transfer, category = null, from, to), SavedEntry(transfer))
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.transfer_failed)) }
                }
            )
        }
    }
}

data class TransferUiState(
    /** Everyday wallets and savings goals. */
    val wallets: List<Wallet> = emptyList(),
    val currencies: List<Currency> = emptyList(),
    val fromWalletId: String? = null,
    val toWalletId: String? = null,
    /** The amount in the source wallet's currency, as plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    /** What the user typed as the amount received; null while it follows the saved rate. */
    val receivedInput: String? = null,
    /** What the transfer cost, in the source wallet's currency. Mostly empty. */
    val fee: String = "",
    val description: String = "",
    val isDebt: Boolean = false,
    val fromError: UiText? = null,
    val toError: UiText? = null,
    val amountError: UiText? = null,
    val receivedError: UiText? = null,
    val feeError: UiText? = null,
    val descriptionError: UiText? = null,
    /** The wallets have not arrived yet. */
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The wallets could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    /** One-off message for a snackbar, e.g. a refused transfer. */
    val message: UiText? = null
) {
    val fromWallet: Wallet? get() = wallets.find { it.id == fromWalletId }
    val toWallet: Wallet? get() = wallets.find { it.id == toWalletId && it.id != fromWalletId }

    /** Every wallet except the source. */
    val destinationChoices: List<Wallet> get() = wallets.filter { it.id != fromWalletId }

    val isCrossCurrency: Boolean
        get() {
            val from = fromWallet ?: return false
            val to = toWallet ?: return false
            return from.currency != to.currency
        }

    val sentDecimals: Int get() = fromWallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT
    val receivedDecimals: Int get() = toWallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT

    /** The amount typed, when it is a valid one. */
    val parsedAmount: BigDecimal? get() = MoneyParser.parsePlainOrNull(amount, sentDecimals)

    /**
     * What the destination receives at the saved rates. Null within one currency, while
     * there is no valid amount, or when a rate is missing.
     */
    val convertedAmount: BigDecimal?
        get() {
            if (!isCrossCurrency) return null
            val sent = parsedAmount ?: return null
            val fromCurrency = currencies.find { it.code == fromWallet?.currency } ?: return null
            val toCurrency = currencies.find { it.code == toWallet?.currency } ?: return null
            return fromCurrency.convert(sent, toCurrency)
        }

    /** The text of the "amount received" field. */
    val received: String
        get() = receivedInput ?: convertedAmount?.let { MoneyFormatter.plain(it, receivedDecimals) }.orEmpty()

    /** The transfer takes more than the source wallet holds, its fee included. Allowed, but worth pointing out. */
    val overdraws: Boolean
        get() {
            val sent = parsedAmount ?: return false
            val from = fromWallet ?: return false
            val fee = (readFee(fee, from) as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO
            return sent + fee > from.balance
        }
}
