package com.youssefsolh.personalwallet.presentation.accounts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.CardOfAccount
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveAccountCardsUseCase
import com.youssefsolh.personalwallet.domain.util.CardExpiry
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.canHaveDebitCards
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.lengthError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Adds a debit card to an account, or changes one. */
@HiltViewModel
class DebitCardViewModel @Inject constructor(
    private val debitCards: DebitCardsUseCase,
    private val walletRepository: WalletRepository,
    private val observeCards: ObserveAccountCardsUseCase,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(DebitCardUiState())
    val uiState: StateFlow<DebitCardUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.isSaved }?.let {
            mapOf("name" to it.name, "account" to it.accountId, "expiry" to it.expiry, "active" to it.isActive.toString())
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /**
     * For the card [cardId], or for a new one of the account [walletId]. [insteadOf] is a wallet that was used for a debit
     * card until now: it gives the card its name, and stays as it is. Safe to call again.
     */
    fun start(cardId: String? = null, walletId: String? = null, insteadOf: String? = null) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = cardId != null) }
        viewModelScope.launch {
            try {
                val wallets = walletRepository.getAllWallets().first()
                val old = wallets.find { it.id == insteadOf }
                val accounts = wallets.accounts(insteadOf)
                val card = cardId?.let { debitCards.find(it) ?: throw DomainException(DomainError.DEBIT_CARD_NOT_FOUND) }
                form.filledIn {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            accounts = accounts,
                            accountId = card?.walletId ?: walletId ?: accounts.usual()?.id,
                            insteadOf = old,
                            name = card?.name ?: old?.name.orEmpty(),
                            expiry = card?.expiry?.let(CardExpiry::toText).orEmpty(),
                            isActive = card?.isActive ?: true,
                            card = card,
                            cashWalletId = wallets.firstOrNull { it.accountType == AccountType.CASH }?.id
                        )
                    }
                }
                putBack()
                if (card != null) observeMonth(card) else observeAccounts(insteadOf)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.error_debit_card_not_found)) }
            }
        }
    }

    private fun List<Wallet>.accounts(insteadOf: String?) = everyday().filter { it.canHaveDebitCards && it.id != insteadOf }

    /** Somebody without an account adds one on the way, and comes back here. */
    private suspend fun observeAccounts(insteadOf: String?) = walletRepository.getAllWallets().collect { wallets ->
        val accounts = wallets.accounts(insteadOf)
        form.filledIn { _uiState.update { it.copy(accounts = accounts, accountId = it.accountId ?: accounts.usual()?.id) } }
    }

    /** With one account there is nothing to choose, and with several the bank account is the likely one. */
    private fun List<Wallet>.usual(): Wallet? = singleOrNull() ?: filter { it.accountType == AccountType.BANK }.singleOrNull()

    private fun putBack() {
        val kept = form.kept() ?: return
        _uiState.update {
            it.copy(
                name = kept["name"].orEmpty(), accountId = kept["account"], expiry = kept["expiry"].orEmpty(), isActive = kept["active"].toBoolean()
            )
        }
    }

    private suspend fun observeMonth(card: DebitCard) =
        observeCards(card.walletId).collect { cards -> _uiState.update { it.copy(month = cards.find { line -> line.card.id == card.id }) } }

    fun onNameChanged(name: String) = _uiState.update {
        it.copy(name = name.cutTo(Limits.NAME_LENGTH), nameError = lengthError(name, Limits.NAME_LENGTH))
    }

    fun onAccountSelected(account: Wallet) = _uiState.update { it.copy(accountId = account.id, accountError = null) }
    fun onExpiryChanged(text: String) = _uiState.update { it.copy(expiry = text.take(MAX_EXPIRY_LENGTH), expiryError = null) }
    fun onActiveChanged(isActive: Boolean) = _uiState.update { it.copy(isActive = isActive) }
    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        if (state.isSaving || state.isSaved || state.isLoading) return
        val name = state.name.trim().cutTo(Limits.NAME_LENGTH)
        val expiry = CardExpiry.parse(state.expiry)
        val checked = state.copy(
            nameError = uiText(R.string.error_debit_card_name).takeIf { name.isEmpty() },
            accountError = uiText(R.string.error_debit_card_account).takeIf { state.account == null },
            expiryError = uiText(R.string.error_debit_card_expiry).takeIf { state.expiry.isNotBlank() && expiry == null }
        )
        val account = state.account
        if (account == null || listOfNotNull(checked.nameError, checked.accountError, checked.expiryError).isNotEmpty()) {
            _uiState.value = checked
            return
        }
        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            val card = state.card
            val result = if (card == null) {
                debitCards.add(account.id, name, expiry)
            } else {
                debitCards.edit(card.id, name, expiry, state.isActive)
            }
            result.fold(
                onSuccess = {
                    if (card == null) savedEntries.announce(uiText(R.string.debit_card_saved, name))
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.debit_card_save_failed)) } }
            )
        }
    }

    /** Its transactions stay. So there is no question before it, only a way back. */
    fun delete() {
        val state = _uiState.value
        val card = state.card ?: return
        if (state.isSaving || state.isSaved) return
        _uiState.update { it.copy(isSaving = true) }
        // The message that offers to undo it outlives this page
        val useCase = debitCards
        viewModelScope.launch {
            useCase.delete(card.id).fold(
                onSuccess = {
                    savedEntries.announce(uiText(R.string.deleted_notice, card.name), Undo { useCase.putBack(card.id).isSuccess })
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.debit_card_save_failed)) } }
            )
        }
    }

    private companion object {
        /** "11 / 2028" */
        const val MAX_EXPIRY_LENGTH = 12
    }
}

data class DebitCardUiState(
    val isEditMode: Boolean = false,
    val name: String = "",
    /** What a debit card can belong to. */
    val accounts: List<Wallet> = emptyList(),
    val accountId: String? = null,
    /** As it stands on the card: "11/28". */
    val expiry: String = "",
    val isActive: Boolean = true,
    /** A wallet that was used for this card until now. */
    val insteadOf: Wallet? = null,
    /** The card that is changed. */
    val card: DebitCard? = null,
    /** What was paid with it this month. */
    val month: CardOfAccount? = null,
    /** Where money goes that is taken out. */
    val cashWalletId: String? = null,
    val nameError: UiText? = null,
    val accountError: UiText? = null,
    val expiryError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    /** Saved or deleted: the page closes. */
    val isSaved: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val account: Wallet? get() = accounts.find { it.id == accountId }
}
