package com.youssefsolh.personalwallet.presentation.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * What can be done with a transaction from every list: delete it, and take that back. The lists
 * and the balances follow by themselves.
 */
@HiltViewModel
class TransactionActionsViewModel @Inject constructor(
    private val sharedExpense: SharedExpenseUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(TransactionActionsState())
    val uiState: StateFlow<TransactionActionsState> = _uiState.asStateFlow()

    /** Asks before it deletes a shared expense of which something was paid back, because those payments go too. */
    fun delete(transaction: Transaction) {
        viewModelScope.launch {
            val paidBack = if (transaction.sharedTotal == null) emptyList() else
                resultOf { sharedExpense.debtsOf(transaction.id) }.getOrDefault(emptyList()).flatMap { it.payments }
            if (paidBack.isEmpty()) deleteNow(transaction) else _uiState.update { it.copy(asksAbout = transaction, paidBack = paidBack) }
        }
    }

    /** The answer to the question that [delete] has asked. */
    fun onAnswer(isConfirmed: Boolean) {
        val transaction = _uiState.value.asksAbout ?: return
        _uiState.update { it.copy(asksAbout = null, paidBack = emptyList()) }
        if (isConfirmed) deleteNow(transaction)
    }

    private fun deleteNow(transaction: Transaction) {
        viewModelScope.launch {
            val deletion = sharedExpense.delete(transaction)
            // A second tap finds nothing to delete. The way back that the first one offers stays
            val isAgain = _uiState.value.undoable?.transaction?.id == transaction.id
            if (isAgain && deletion.isSuccess && deletion.getOrNull() == null) return@launch
            _uiState.value = deletion.fold(
                onSuccess = { TransactionActionsState(uiText(R.string.transaction_deleted), undoable = it) },
                onFailure = { e ->
                    Log.w(TAG, "Deleting a transaction failed", e)
                    TransactionActionsState(e.toUiText(R.string.transaction_delete_failed))
                }
            )
        }
    }

    fun undo(deletion: DeletedTransaction) {
        viewModelScope.launch {
            sharedExpense.undoDelete(deletion).onFailure { e ->
                Log.w(TAG, "Bringing back a transaction failed", e)
                _uiState.value = TransactionActionsState(e.toUiText(R.string.transaction_undo_failed))
            }
        }
    }

    fun onMessageShown() = _uiState.update { TransactionActionsState() }

    private companion object {
        const val TAG = "TransactionActions"
    }
}

data class TransactionActionsState(
    val message: UiText? = null,
    /** Comes with the message that a transaction was deleted, for its Undo button. */
    val undoable: DeletedTransaction? = null,
    /** Something was paid back of this one, so the user is asked before it is deleted. */
    val asksAbout: Transaction? = null,
    val paidBack: List<DebtPayment> = emptyList()
)
