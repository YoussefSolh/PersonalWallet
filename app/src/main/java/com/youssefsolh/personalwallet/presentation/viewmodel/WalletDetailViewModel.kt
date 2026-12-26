package com.youssefsolh.personalwallet.presentation.viewmodel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionSearch
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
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
 * One wallet with its transactions, which can be searched and filtered.
 *
 * The wallet, its transactions and the categories are all observed, so the balance and
 * the list follow every change (a new transaction, an edit, a delete) without a reload.
 */
@HiltViewModel
class WalletDetailViewModel @Inject constructor(
    private val search: TransactionSearch,
    private val deleteWalletUseCase: DeleteWalletUseCase,
    private val csvExporter: CsvExporter,
    private val savedEntries: SavedEntries,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(WalletDetailUiState())
    val uiState: StateFlow<WalletDetailUiState> = _uiState.asStateFlow()

    val searchActions = SearchActions(
        onTextChanged = search::onTextChanged,
        onFiltersChanged = search::onFiltersChanged,
        onClear = search::clear,
        onLoadMore = search::loadMore,
        onRetry = search::retry
    )

    private var walletId: String? = null

    /** True while this screen deletes its own wallet, so the wallet disappearing is not reported as an error. */
    private var deletingWallet = false

    /** Starts showing the wallet. Calling it again changes nothing. */
    fun loadWallet(id: String) {
        if (walletId != null) return
        walletId = id
        search.start(viewModelScope, savedState, ownWalletId = id)
        viewModelScope.launch { search.state.collect { list -> show(id, list) } }
    }

    private fun show(id: String, list: TransactionSearchState) {
        val wallet = list.wallets.firstOrNull { it.id == id }
        // The screen that shows the last of the wallet is about to close
        if (wallet == null && deletingWallet) return
        val isMissing = wallet == null && !list.isLoading && list.error == null
        _uiState.update {
            it.copy(
                wallet = wallet,
                list = list,
                error = if (isMissing) uiText(R.string.error_wallet_not_found) else list.error
            )
        }
    }

    /** The screen came to the front. */
    fun onShown() {
        val id = walletId ?: return
        search.onShown()
        viewModelScope.launch {
            resultOf { deleteWalletUseCase.leavesDebts(id) }.onSuccess { leaves -> _uiState.update { it.copy(leavesDebts = leaves) } }
        }
    }

    /** Deletes the wallet being viewed. [WalletDetailUiState.walletDeleted] turns true once it is gone. */
    fun deleteWallet() {
        val id = walletId ?: return
        if (deletingWallet) return
        deletingWallet = true
        val name = _uiState.value.wallet?.name.orEmpty()
        viewModelScope.launch {
            deleteWalletUseCase(id).fold(
                onSuccess = {
                    savedEntries.announce(uiText(R.string.deleted_notice, name))
                    _uiState.update { it.copy(walletDeleted = true) }
                },
                onFailure = { e ->
                    deletingWallet = false
                    _uiState.update { it.copy(message = e.toUiText(R.string.wallet_delete_failed)) }
                    // Pick up whatever state the wallet is in now
                    show(id, search.state.value)
                }
            )
        }
    }

    /**
     * Writes the transactions that match the search and filters, also those not loaded yet,
     * to a CSV file. The file's address appears in [WalletDetailUiState.exportedFile] for
     * the screen to share.
     */
    fun exportCsv(detailed: Boolean) {
        val state = _uiState.value
        val wallet = state.wallet ?: return
        if (state.isExporting) return
        if (state.list.days.isEmpty()) {
            _uiState.update { it.copy(message = uiText(R.string.export_nothing)) }
            return
        }
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            // Better no file than one that silently lacks the older half
            val exported = resultOf { allRows(state.list) }.mapCatching { rows -> export(rows, wallet, detailed) }
            exported.fold(
                onSuccess = { uri -> _uiState.update { it.copy(isExporting = false, exportedFile = uri) } },
                onFailure = {
                    _uiState.update { it.copy(isExporting = false, message = uiText(R.string.export_failed)) }
                }
            )
        }
    }

    private suspend fun allRows(list: TransactionSearchState): List<TransactionWithCategory> {
        val rows = if (list.hasMore) search.everything().rows else list.rows.toList()
        // What was lent with a bill is a transaction of its own in the file, or its amounts would not be the balance
        return rows.flatMap { row -> listOf(row.item) + row.sharing?.lentRows.orEmpty().map { it.item } }
    }

    private suspend fun export(rows: List<TransactionWithCategory>, wallet: Wallet, detailed: Boolean): Uri =
        csvExporter.export(rows, wallet.name, detailed).getOrThrow()

    fun onExportShared() = _uiState.update { it.copy(exportedFile = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

data class WalletDetailUiState(
    val wallet: Wallet? = null,
    /** The wallet's transactions that match the search and filters. */
    val list: TransactionSearchState = TransactionSearchState(),
    /** The wallet could not be loaded or no longer exists; shown instead of the list. */
    val error: UiText? = null,
    /** One-off message for a snackbar, e.g. a refused delete. */
    val message: UiText? = null,
    val isExporting: Boolean = false,
    /** A CSV file that is ready to be shared. */
    val exportedFile: Uri? = null,
    /** Friends still owe something of what this wallet has paid. The question before it is deleted says that this stays. */
    val leavesDebts: Boolean = false,
    /** The wallet was deleted from this screen, which should now close. */
    val walletDeleted: Boolean = false
)
