package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetWalletByIdUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * The form for creating a wallet or editing one. The form's text lives here, so it
 * survives the screen being rebuilt (rotation, a theme change).
 */
@HiltViewModel
class AddWalletViewModel @Inject constructor(
    private val createWalletUseCase: CreateWalletUseCase,
    private val getWalletByIdUseCase: GetWalletByIdUseCase,
    private val editWalletUseCase: EditWalletUseCase,
    private val currencyRepository: CurrencyRepository,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddWalletUiState())
    val uiState: StateFlow<AddWalletUiState> = _uiState.asStateFlow()

    private var started = false
    private var walletId: String? = null

    /** The balance and the currency as they were put into the form, to tell whether the user changed them. */
    private var loadedBalance: String? = null
    private var loadedCurrency: String? = null

    /** Loads the form for a new wallet, or for [walletId] when editing. Safe to call again. */
    fun start(walletId: String?) {
        if (started) return
        started = true
        this.walletId = walletId
        _uiState.update { it.copy(isEditMode = walletId != null, isLoading = walletId != null) }

        viewModelScope.launch {
            currencyRepository.getAllCurrencies()
                .catch { emit(emptyList()) }
                .collect { currencies -> _uiState.update { it.copy(currencies = currencies) } }
        }
        if (walletId == null) {
            restoreForm()
            preselectDefaultCurrency()
        } else {
            loadWallet(walletId)
        }
        savedState.keepForm {
            _uiState.value.takeUnless { it.isLoading || it.isSaved }?.let {
                mapOf(
                    "name" to it.name,
                    "balance" to it.balance.takeIf { text -> text != loadedBalance },
                    "currency" to it.currencyCode
                )
            }
        }
    }

    private fun restoreForm() {
        val form = savedState.keptForm() ?: return
        _uiState.update {
            it.copy(
                name = form["name"].orEmpty(),
                balance = form["balance"] ?: it.balance,
                currencyCode = form["currency"] ?: it.currencyCode
            )
        }
    }

    private fun preselectDefaultCurrency() {
        viewModelScope.launch {
            val default = try {
                currencyRepository.getDefaultCurrencySync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            // Keep the user's choice if they were quicker than the lookup
            _uiState.update { if (it.currencyCode == null) it.copy(currencyCode = default?.code) else it }
        }
    }

    private fun loadWallet(id: String) {
        viewModelScope.launch {
            try {
                val wallet = getWalletByIdUseCase(id) ?: throw DomainException(DomainError.WALLET_NOT_FOUND)
                val locked = editWalletUseCase.hasTransactions(id)
                val balance = MoneyFormatter.plain(wallet.balance, wallet.unit.decimals)
                loadedBalance = balance
                loadedCurrency = wallet.currency
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        name = wallet.name,
                        balance = balance,
                        currencyCode = wallet.currency,
                        currencyLocked = locked
                    )
                }
                restoreForm()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.wallet_load_failed)) }
            }
        }
    }

    fun onNameChanged(name: String) = _uiState.update {
        it.copy(name = name.cutTo(Limits.NAME_LENGTH), nameError = lengthError(name, Limits.NAME_LENGTH))
    }

    fun onBalanceChanged(balance: String) =
        _uiState.update { it.copy(balance = MoneyParser.shorten(balance), balanceError = null) }

    fun onCurrencySelected(currency: Currency) =
        _uiState.update { it.copy(currencyCode = currency.code, currencyError = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Checks the form and saves it. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isSaving || state.isSaved || state.isLoading) return

        val name = state.name.trim().cutTo(Limits.NAME_LENGTH)
        val nameError = when {
            name.isEmpty() -> uiText(R.string.error_wallet_name_required)
            name.length < MIN_NAME_LENGTH -> uiText(R.string.error_wallet_name_short, MIN_NAME_LENGTH)
            else -> null
        }
        // A new wallet may start empty. Negative balances are allowed (credit cards, overdrafts).
        val balanceText = if (!state.isEditMode && state.balance.isBlank()) "0" else state.balance
        // Something may have been booked while the form was open. A balance the user did not touch
        // must not be "corrected" back to what the form still says. It is not checked either: it
        // may have grown beyond what can be typed. Another currency can have fewer decimals, though
        val currencyCode = state.currencyCode
        val decimals = state.selectedCurrency?.decimals ?: CurrencyDecimals.DEFAULT
        val parsedBalance = if (state.balance == loadedBalance && currencyCode == loadedCurrency) {
            null
        } else {
            MoneyParser.parsePlain(balanceText, decimals, allowZero = true, allowNegative = true)
        }
        val balanceError = (parsedBalance as? MoneyParser.Result.Error)?.toUiText(decimals)
        val balance = (parsedBalance as? MoneyParser.Result.Ok)?.value
        val currencyError = if (currencyCode == null) uiText(R.string.error_currency_required) else null

        if (nameError != null || balanceError != null || currencyCode == null) {
            _uiState.update {
                it.copy(nameError = nameError, balanceError = balanceError, currencyError = currencyError)
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, nameError = null, balanceError = null, currencyError = null) }
        viewModelScope.launch {
            val id = walletId
            val result = if (id != null) {
                editWalletUseCase(id, name, balance, currencyCode)
            } else {
                try {
                    createWalletUseCase(name = name, initialBalance = balance ?: BigDecimal.ZERO, currency = currencyCode)
                    Result.success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            result.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isSaved = true) } },
                onFailure = { e ->
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.wallet_save_failed)) }
                }
            )
        }
    }

    private companion object {
        const val MIN_NAME_LENGTH = 2
    }
}

data class AddWalletUiState(
    val isEditMode: Boolean = false,
    val name: String = "",
    /** The balance as plain text, see [MoneyParser.parsePlain]. */
    val balance: String = "",
    val currencyCode: String? = null,
    val currencies: List<Currency> = emptyList(),
    /** True when the wallet has transactions, so its currency can't change. */
    val currencyLocked: Boolean = false,
    val nameError: UiText? = null,
    val balanceError: UiText? = null,
    val currencyError: UiText? = null,
    /** Loading the wallet to edit. */
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The wallet to edit could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    /** One-off message for a snackbar, e.g. a failed save. */
    val message: UiText? = null
) {
    val selectedCurrency: Currency? get() = currencies.firstOrNull { it.code == currencyCode }
}
