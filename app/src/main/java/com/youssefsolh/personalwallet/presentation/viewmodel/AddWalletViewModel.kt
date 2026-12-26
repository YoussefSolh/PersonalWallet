package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetWalletByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletUse
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.accounts.AccountForm
import com.youssefsolh.personalwallet.presentation.accounts.AccountKind
import com.youssefsolh.personalwallet.presentation.cards.BillBefore
import com.youssefsolh.personalwallet.presentation.cards.CardForm
import com.youssefsolh.personalwallet.presentation.cards.withOtherSign
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    private val addCurrency: AddCurrencyUseCase,
    private val getOnlineRate: GetOnlineRateUseCase,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddWalletUiState())
    val uiState: StateFlow<AddWalletUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState, notes = setOf("choosing")) { state ->
        state.takeUnless { it.isLoading || it.isSaved }?.let {
            mapOf(
                "name" to it.name,
                "balance" to it.balance,
                "currency" to it.currencyCode,
                "rate" to it.newCurrency?.rate?.text,
                "fetched" to it.newCurrency?.rate?.fetchedAt?.toString(),
                "inTotal" to it.isInTotal.toString(),
                "choosing" to it.isChoosingKind.toString()
            ) + it.card.toFields() + it.account.toFields()
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false
    private var walletId: String? = null

    /** The balance and the currency as they were put into the form, to tell whether the user changed them. */
    private var loadedBalance: String? = null
    private var loadedCurrency: String? = null
    private var loadedLimit: BigDecimal? = null
    private var loadedAccount: AccountTerms? = null
    private var wasCard = false

    /** Loads the form for a new wallet, or for [walletId] when editing. Safe to call again. */
    fun start(walletId: String?) {
        if (started) return
        started = true
        this.walletId = walletId
        com.youssefsolh.personalwallet.Diag.wallet = { _uiState.value.toString().take(1500) }
        com.youssefsolh.personalwallet.Diag.log("VM start $walletId")
        form.filledIn { _uiState.update { it.copy(isEditMode = walletId != null, isLoading = walletId != null, isChoosingKind = walletId == null) } }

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
    }

    private fun restoreForm() {
        val kept = form.kept() ?: return
        _uiState.update {
            it.copy(
                name = kept["name"].orEmpty(),
                balance = kept["balance"].orEmpty(),
                currencyCode = kept["currency"],
                newCurrency = NewCurrency.restored(kept["currency"], kept["rate"], kept["fetched"]),
                isInTotal = kept["inTotal"]?.toBoolean() ?: it.isInTotal,
                card = CardForm.restored(kept),
                account = AccountForm.restored(kept),
                isChoosingKind = kept["choosing"].toBoolean()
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
            form.filledIn { _uiState.update { if (it.currencyCode == null) it.copy(currencyCode = default?.code) else it } }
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
                loadedLimit = wallet.creditLimit
                val account = AccountForm.of(wallet)
                loadedAccount = account.toTerms(wallet.unit.decimals, wallet.lowBalance)
                wasCard = wallet.isCard
                form.filledIn {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            name = wallet.name,
                            balance = if (wallet.isCard) withOtherSign(balance) else balance,
                            currencyCode = wallet.currency,
                            currencyLocked = locked,
                            isInTotal = wallet.isInTotal,
                            today = LocalDays.number(wallet.createdAt),
                            card = CardForm.of(wallet),
                            account = account
                        )
                    }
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

    /** A currency of the app, or any other from the list of all. */
    fun onCurrencyChosen(chosen: CatalogCurrency) = _uiState.update { state ->
        state.copy(
            currencyCode = chosen.code,
            currencyError = null,
            newCurrency = NewCurrency(chosen).takeIf { state.currencies.none { it.code == chosen.code } }
        )
    }

    /** The user has added one of their own on the way, on a screen of its own. */
    fun onCurrencyAdded(code: String) =
        _uiState.update { it.copy(currencyCode = code, currencyError = null, newCurrency = null) }

    fun onRateChanged(text: String) = updateNewCurrency { it.copy(rate = it.rate.typed(text)) }

    fun fetchRate() {
        val new = _uiState.value.newCurrency ?: return
        if (new.rate.isFetching) return
        viewModelScope.launch {
            getOnlineRate.fetchInto(new.currency.code) { change ->
                // Unless another currency was chosen while the answer was on its way
                updateNewCurrency { if (it.currency.code == new.currency.code) it.copy(rate = change(it.rate)) else it }
            }
        }
    }

    private fun updateNewCurrency(change: (NewCurrency) -> NewCurrency) =
        _uiState.update { it.copy(newCurrency = it.newCurrency?.let(change)) }

    fun onInTotalChanged(isInTotal: Boolean) = _uiState.update { it.copy(isInTotal = isInTotal) }

    /** The balance stays the same. A card only says it as what is owed. */
    fun onCardChosen(isCard: Boolean) = _uiState.update { it.asCard(isCard) }

    private fun AddWalletUiState.asCard(isCard: Boolean): AddWalletUiState =
        if (card.isCard == isCard) this else copy(card = card.copy(isCard = isCard), balance = withOtherSign(balance), balanceError = null)

    /** What kind of wallet it is. A debit card is none, so it is not for this form. */
    fun onKindChosen(kind: AccountKind) {
        val choose = {
            _uiState.update {
                val isCard = kind == AccountKind.CREDIT_CARD
                it.asCard(isCard).copy(account = if (isCard) it.account else it.account.of(kind.type), isChoosingKind = false)
            }
        }
        // For a new wallet it is only the way into the form, and nothing that could be lost
        if (walletId == null) form.filledIn(choose) else choose()
    }

    fun onChooseKind(isChoosing: Boolean) = _uiState.update { it.copy(isChoosingKind = isChoosing) }

    fun onAccountChanged(account: AccountForm) = _uiState.update { it.copy(account = account) }

    fun onCardChanged(card: CardForm) = _uiState.update { it.copy(card = card) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Checks the form and saves it. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        com.youssefsolh.personalwallet.Diag.log("SAVE called currency=${state.currencyCode} new=${state.newCurrency != null} saving=${state.isSaving} saved=${state.isSaved} name=${state.name} balance=${state.balance}")
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isSaving || state.isSaved || state.isLoading) return

        val name = state.name.trim().cutTo(Limits.NAME_LENGTH)
        val nameError = when {
            name.isEmpty() -> uiText(R.string.error_wallet_name_required)
            name.length < MIN_NAME_LENGTH -> uiText(R.string.error_wallet_name_short, MIN_NAME_LENGTH)
            else -> null
        }
        // A new wallet may start empty. Negative balances are allowed (overdrafts). What is owed on a card is one
        val typedBalance = if (state.card.isCard) withOtherSign(state.balance) else state.balance
        val balanceText = if (!state.isEditMode && state.balance.isBlank()) "0" else typedBalance
        // Something may have been booked while the form was open. A balance the user did not touch
        // must not be "corrected" back to what the form still says. It is not checked either: it
        // may have grown beyond what can be typed. Another currency can have fewer decimals, though
        val currencyCode = state.currencyCode
        val decimals = state.selectedCurrency?.decimals ?: CurrencyDecimals.DEFAULT
        val parsedBalance = if (typedBalance == loadedBalance && currencyCode == loadedCurrency) {
            null
        } else {
            MoneyParser.parsePlain(balanceText, decimals, allowZero = true, allowNegative = true)
        }
        val balanceError = (parsedBalance as? MoneyParser.Result.Error)?.toUiText(decimals)
        val balance = (parsedBalance as? MoneyParser.Result.Ok)?.value
        val currencyError = if (currencyCode == null) uiText(R.string.error_currency_required) else null
        val newCurrency = state.newCurrency?.checked()
        val storedLimit = loadedLimit.takeIf { currencyCode == loadedCurrency }
        // What is owed at the start can only be said once: as soon as something is booked, the start is what it is
        val owed = state.billBefore?.let { MoneyParser.parsePlainOrNull(typedBalance, decimals, allowNegative = true) }?.negate()
        val card = state.card.checked(decimals, storedLimit)
            .run { if (owed == null) copy(onBillError = null) else withBillChecked(owed, decimals, isRequired = !state.isEditMode) }
        val storedLow = loadedAccount?.lowBalance.takeIf { currencyCode == loadedCurrency }
        val account = if (card.isCard) state.account else state.account.checked(decimals, storedLow)

        if (nameError != null || balanceError != null || currencyCode == null || newCurrency?.rate?.error != null || card.hasErrors ||
            !card.isCard && account.hasErrors
        ) {
            _uiState.update {
                it.copy(
                    nameError = nameError, balanceError = balanceError, currencyError = currencyError, newCurrency = newCurrency, card = card,
                    account = account
                )
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, nameError = null, balanceError = null, currencyError = null, card = card, account = account) }
        val terms = card.toTerms(decimals, storedLimit).takeIf { card.isCard }?.copy(openingOnBill = owed?.let { card.amountOnBill(it, decimals) })
        val accountTerms = account.toTerms(decimals, storedLow)
        val use = when {
            terms != null -> WalletUse.Card(terms)
            accountTerms != loadedAccount -> WalletUse.Account(accountTerms)
            else -> WalletUse.Everyday.takeIf { wasCard }
        }
        viewModelScope.launch {
            val id = walletId
            val result = resultOf {
                // It stays in the app even when the wallet cannot be saved: then it can be chosen again
                if (newCurrency != null) add(newCurrency.toCurrency(now = System.currentTimeMillis()))
                if (id != null) {
                    editWalletUseCase(id, name, balance, currencyCode, state.isInTotal, use).getOrThrow()
                } else {
                    createWalletUseCase(
                        name = name,
                        initialBalance = balance ?: BigDecimal.ZERO,
                        currency = currencyCode,
                        isInTotal = state.isInTotal,
                        card = terms,
                        account = accountTerms.takeIf { terms == null && it != AccountTerms() }
                    )
                }
            }
            com.youssefsolh.personalwallet.Diag.log("SAVE result $result")
            result.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isSaved = true) } },
                onFailure = { e ->
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.wallet_save_failed)) }
                }
            )
        }
    }

    private suspend fun add(currency: Currency) {
        addCurrency(currency).getOrThrow()
        _uiState.update { state ->
            state.copy(currencies = state.currencies.filterNot { it.code == currency.code } + currency, newCurrency = null)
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
    /** The currencies of the app. */
    val currencies: List<Currency> = emptyList(),
    /** Set when the chosen currency is not one of them yet. It is added together with the wallet. */
    val newCurrency: NewCurrency? = null,
    /** True when the wallet has transactions, so its currency can't change. */
    val currencyLocked: Boolean = false,
    /** Whether the wallet counts in the total balance. */
    val isInTotal: Boolean = true,
    /** Whether it is a credit card, and what is known about that. The [balance] is what is owed then. */
    val card: CardForm = CardForm(),
    /** What else is known about it when it is no credit card. */
    val account: AccountForm = AccountForm(),
    /** The page with all kinds is there instead of the form. A new wallet begins with it. */
    val isChoosingKind: Boolean = false,
    /** The day on which the wallet was or is added. */
    val today: Long = LocalDays.number(System.currentTimeMillis()),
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
    val selectedCurrency: Currency?
        get() = currencies.firstOrNull { it.code == currencyCode } ?: newCurrency?.preview(others = currencies)

    /** Null when the user has not said what it is. */
    val kind: AccountKind? get() = if (card.isCard) AccountKind.CREDIT_CARD else AccountKind.of(account.type)

    /** The bill made before the card is added, while something is owed on it and nothing has been booked. */
    val billBefore: BillBefore?
        get() = if (!card.isCard || currencyLocked || balance.none { it in '1'..'9' } || balance.trim().startsWith('-')) {
            null
        } else {
            card.billBefore(today)
        }

    /** What the rate of a new currency is counted from. Null while there is no currency at all. */
    val defaultCurrencyCode: String? get() = currencies.firstOrNull { it.isDefault }?.code
}
