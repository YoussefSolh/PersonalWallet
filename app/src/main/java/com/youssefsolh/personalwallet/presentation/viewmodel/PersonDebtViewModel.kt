package com.youssefsolh.personalwallet.presentation.viewmodel

import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ExpenseName
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One debt with a person: what is left, the payments, and recording another one. */
@HiltViewModel
class PersonDebtViewModel @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val personDebtUseCase: PersonDebtUseCase,
    private val savedEntries: SavedEntries,
    private val sharedExpense: SharedExpenseUseCase,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonDebtUiState())
    val uiState: StateFlow<PersonDebtUiState> = _uiState.asStateFlow()

    /** Of the payment. Not while it is being saved: it would come back as a second one. */
    private val form = FormMemory(savedState, _uiState) { state ->
        state.payment?.takeUnless { state.isBusy }?.let {
            mapOf("amount" to it.amount, "wallet" to it.walletId, "date" to it.date.toString())
        }
    }
    val hasPaymentChanges: Flow<Boolean> = form.hasChanges

    private var debtId: String? = null

    fun start(debtId: String) {
        if (this.debtId != null) return
        this.debtId = debtId
        form.kept()?.let { kept ->
            _uiState.update {
                it.copy(
                    payment = PaymentForm(
                        amount = kept["amount"].orEmpty(),
                        walletId = kept["wallet"],
                        date = kept["date"]?.toLongOrNull() ?: System.currentTimeMillis()
                    )
                )
            }
        }
        readExpense(debtId)
        viewModelScope.launch {
            try {
                combine(
                    debtRepository.getAll(),
                    currencyRepository.getAllCurrencies(),
                    getAllWalletsUseCase()
                ) { debts, currencies, wallets ->
                    val item = debts.firstOrNull { it.debt.id == debtId }
                    val row = item?.let {
                        PersonDebtRow(
                            item = it,
                            unit = currencies.associateBy { currency -> currency.code }.unitOf(it.debt.currency),
                            isOverdue = it.isOverdue(System.currentTimeMillis())
                        )
                    }
                    // Payments are in the debt's currency, so only its wallets can take them
                    row to wallets.everyday().filter { it.currency == item?.debt?.currency }
                }.collect { (row, wallets) ->
                    _uiState.update {
                        it.copy(
                            row = row ?: it.row,
                            wallets = wallets,
                            isLoading = false,
                            // Gone because this screen deleted it is not an error
                            loadError = if (row == null && !it.isDeleted && !it.isBusy) {
                                uiText(R.string.error_debt_not_found)
                            } else {
                                null
                            }
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    private fun readExpense(debtId: String) {
        viewModelScope.launch {
            resultOf { sharedExpense.nameOfExpense(debtId) }.onSuccess { name -> _uiState.update { it.copy(expenseName = name?.let(::nameText)) } }
        }
    }

    /** An expense without a description is called by its category. */
    private fun nameText(name: ExpenseName): UiText =
        name.description?.let { UiText.Plain(it) } ?: builtInCategoryNameRes(name.categoryId)?.let { uiText(it) }
            ?: UiText.Plain(name.categoryName.orEmpty())

    /** Opens the form for a payment, filled in for paying back everything that is left. */
    fun startPayment() = form.filledIn {
        _uiState.update { state ->
            val row = state.row ?: return@update state
            // A debt that went through a wallet is probably paid back through one as well
            state.copy(
                payment = PaymentForm(
                    amount = MoneyFormatter.plain(row.item.remaining, row.unit.decimals),
                    walletId = state.wallets.firstOrNull()?.id.takeIf { row.item.debt.transactionId != null },
                    date = System.currentTimeMillis()
                )
            )
        }
    }

    fun closePayment() = _uiState.update { it.copy(payment = null) }

    fun onPaymentAmountChanged(amount: String) =
        updateForm { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    fun onPaymentWalletSelected(wallet: Wallet?) = updateForm { it.copy(walletId = wallet?.id) }

    fun onPaymentDatePicked(pickerMillis: Long) =
        updateForm { it.copy(date = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.date)) }

    private fun updateForm(change: (PaymentForm) -> PaymentForm) =
        _uiState.update { it.copy(payment = it.payment?.let(change)) }

    fun savePayment() {
        val state = _uiState.value
        val form = state.payment ?: return
        val row = state.row ?: return
        val item = row.item
        val amount = readAmount(form.amount, row.unit.decimals, stored = item.remaining)
        val error = when {
            amount is MoneyParser.Result.Error -> amount.toUiText(row.unit.decimals)
            amount is MoneyParser.Result.Ok && amount.value > item.remaining -> uiText(R.string.error_payment_too_large)
            else -> null
        }
        if (error != null || amount !is MoneyParser.Result.Ok) {
            updateForm { it.copy(amountError = error) }
            return
        }
        run(R.string.debt_payment_failed) {
            personDebtUseCase.addPayment(item.debt.id, amount.value, form.date, form.walletId).map { payment ->
                closePayment()
                savedEntries.announce(
                    uiText(R.string.debt_payment_saved),
                    Undo { personDebtUseCase.undoPayments(listOf(payment)).isSuccess }
                )
            }
        }
    }

    /** Deletes the payment without a question, because the message about it can bring it back. */
    fun deletePayment(paymentId: String) {
        val id = debtId ?: return
        run(R.string.debt_payment_delete_failed) {
            personDebtUseCase.deletePayment(id, paymentId).map { deleted ->
                val text = uiText(R.string.debt_payment_deleted)
                if (deleted == null) {
                    // It was gone already
                    savedEntries.announce(text)
                } else {
                    savedEntries.announce(text, Undo { personDebtUseCase.restorePayment(deleted).isSuccess })
                }
            }
        }
    }

    fun delete() {
        val id = debtId ?: return
        val debt = _uiState.value.row?.item?.debt
        run(R.string.debt_delete_failed) {
            // The money for a bill was spent, whoever pays it in the end
            (if (debt?.expenseId != null) sharedExpense.giveUp(id) else personDebtUseCase.delete(id)).map {
                if (debt?.expenseId != null) {
                    savedEntries.announce(uiText(R.string.share_given_up))
                    _uiState.update { it.copy(isDeleted = true) }
                    return@map
                }
                val name = listOfNotNull(debt?.person, debt?.description?.ifEmpty { null }).joinToString(" · ")
                savedEntries.announce(uiText(R.string.deleted_notice, name))
                _uiState.update { it.copy(isDeleted = true) }
            }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** One change at a time, so that a second tap cannot record a payment twice. */
    private fun run(@StringRes failure: Int, work: suspend () -> Result<Unit>) {
        if (_uiState.value.isBusy || _uiState.value.isDeleted) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            work().fold(
                onSuccess = { _uiState.update { it.copy(isBusy = false) } },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(isBusy = false, payment = null, message = e.toUiText(failure))
                    }
                }
            )
        }
    }
}

data class PaymentForm(
    val amount: String = "",
    /** Null when the money does not go through a wallet of the app. */
    val walletId: String? = null,
    val date: Long = 0L,
    val amountError: UiText? = null
)

data class PersonDebtUiState(
    val row: PersonDebtRow? = null,
    /** The wallets a payment can go through. */
    val wallets: List<Wallet> = emptyList(),
    val payment: PaymentForm? = null,
    /** What the expense that the debt came from is called. Null for any other debt. */
    val expenseName: UiText? = null,
    val isBusy: Boolean = false,
    /** The debt was deleted from this screen, which should now close. */
    val isDeleted: Boolean = false,
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null
)
