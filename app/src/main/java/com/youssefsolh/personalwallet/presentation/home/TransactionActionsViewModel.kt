package com.youssefsolh.personalwallet.presentation.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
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
    private val deleteTransaction: DeleteTransactionUseCase,
    private val undoDeleteTransaction: UndoDeleteTransactionUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(TransactionActionsState())
    val uiState: StateFlow<TransactionActionsState> = _uiState.asStateFlow()

    fun delete(transaction: Transaction) {
        viewModelScope.launch {
            val deletion = deleteTransaction(transaction)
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
            undoDeleteTransaction(deletion).onFailure { e ->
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
    val undoable: DeletedTransaction? = null
)
