package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.GetActiveDebtsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SettleDebtUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@HiltViewModel
class DebtViewModel @Inject constructor(
    private val getActiveDebtsUseCase: GetActiveDebtsUseCase,
    private val settleDebtUseCase: SettleDebtUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DebtUiState())
    val uiState: StateFlow<DebtUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        watchDebts()
    }

    /** Starts over after the debts could not be loaded. */
    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        watchDebts()
    }

    private fun watchDebts() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                combine(getActiveDebtsUseCase(), getAllWalletsUseCase()) { debts, wallets ->
                    val walletsById = wallets.associateBy { it.id }
                    debts.map { debt ->
                        DebtRow(
                            debt = debt,
                            fromWallet = debt.fromWalletId?.let { walletsById[it] },
                            toWallet = debt.toWalletId?.let { walletsById[it] }
                        )
                    }
                }.collect { rows ->
                    _uiState.update { it.copy(debts = rows, isLoading = false, loadError = null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    /**
     * Settles the debt with [debtId]: a transfer back is recorded and the debt leaves the
     * list. One at a time, so a second tap cannot settle twice.
     */
    fun settle(debtId: String) {
        val state = _uiState.value
        if (state.settlingId != null) return
        val row = state.debts.firstOrNull { it.debt.id == debtId } ?: return

        _uiState.update { it.copy(settlingId = debtId) }
        viewModelScope.launch {
            val message = settleDebtUseCase(row.debt).fold(
                onSuccess = { uiText(R.string.debts_settled) },
                onFailure = { error -> error.toUiText(R.string.debts_settle_failed) }
            )
            _uiState.update { it.copy(settlingId = null, message = message) }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

/** An open debt and the wallets it is between. A wallet is null once it has been deleted. */
data class DebtRow(
    val debt: Transaction,
    val fromWallet: Wallet?,
    val toWallet: Wallet?
) {
    /**
     * What settling moves back, in the currency of the wallet that received the money. Once that
     * wallet is deleted, it is what the other one gets.
     */
    val amountToReturn: BigDecimal get() = debt.destinationAmount?.takeIf { toWallet != null } ?: debt.amount

    /** How the debt's amount and [amountToReturn] are written. */
    val sentUnit: MoneyUnit get() = fromWallet?.unit ?: MoneyUnit.ofCode(debt.originalCurrency)
    val returnUnit: MoneyUnit get() = toWallet?.unit ?: sentUnit

    /** True when the two wallets hold different currencies, so the two amounts differ. */
    val isCrossCurrency: Boolean
        get() = fromWallet != null && toWallet != null && fromWallet.currency != toWallet.currency
}

data class DebtUiState(
    val debts: List<DebtRow> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    /** The debt being settled right now, if any. */
    val settlingId: String? = null,
    val message: UiText? = null
)
