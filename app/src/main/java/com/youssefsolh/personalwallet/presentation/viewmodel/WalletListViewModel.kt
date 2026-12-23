package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.ClaimGuestDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

@HiltViewModel
class WalletListViewModel @Inject constructor(
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val authRepository: AuthRepository,
    private val currencyRepository: CurrencyRepository,
    private val claimGuestDataUseCase: ClaimGuestDataUseCase,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(WalletListUiState())
    val uiState: StateFlow<WalletListUiState> = _uiState.asStateFlow()

    /** Bumped to load again after a failure. */
    private val reload = MutableStateFlow(0)

    init {
        observeWallets()
        observeCurrentUser()
    }

    /**
     * One collector for the list. The database flows re-emit on every change, so the
     * list and the total stay current without the screen asking again. A failure is
     * shown with a way to try again, which restarts the query.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeWallets() {
        viewModelScope.launch {
            reload.flatMapLatest {
                flow<WalletListUiState> {
                    emitAll(
                        combine(
                            getAllWalletsUseCase(),
                            currencyRepository.getAllCurrencies(),
                            currencyRepository.getDefaultCurrency()
                        ) { wallets, currencies, defaultCurrency ->
                            WalletListUiState(
                                wallets = wallets,
                                totalBalance = calculateTotalBalance(wallets, currencies, defaultCurrency),
                                defaultCurrency = defaultCurrency,
                                isLoading = false
                            )
                        }
                    )
                }.catch { e ->
                    Log.w(TAG, "Loading wallets failed", e)
                    emit(
                        WalletListUiState(
                            isLoading = false,
                            error = UiText.Resource(R.string.dashboard_load_failed)
                        )
                    )
                }
            }.collect { loaded ->
                // The signed-in user and the question about guest data have their own sources
                _uiState.update { loaded.copy(currentUser = it.currentUser, moveDataQuestion = it.moveDataQuestion) }
            }
        }
    }

    /**
     * Calculate total balance by converting all wallet balances to the default currency.
     */
    private fun calculateTotalBalance(
        wallets: List<Wallet>,
        currencies: List<Currency>,
        defaultCurrency: Currency?
    ): BigDecimal {
        if (defaultCurrency == null) {
            // If no default currency, just sum up all balances (fallback)
            return wallets.sumOf { it.balance }
        }

        // Create a map for quick currency lookup
        val currencyMap = currencies.associateBy { it.code }

        return wallets.sumOf { wallet ->
            val walletCurrency = currencyMap[wallet.currency]
            if (walletCurrency == null || wallet.currency == defaultCurrency.code || walletCurrency.exchangeRateToDefault.signum() <= 0) {
                // Already in the default currency, or there is no usable rate to convert with
                wallet.balance
            } else {
                // exchangeRateToDefault is how much of this currency equals 1 default unit,
                // so converting to the default currency divides by it
                wallet.balance.divide(walletCurrency.exchangeRateToDefault, 2, RoundingMode.HALF_UP)
            }
        }
    }

    private fun observeCurrentUser() {
        viewModelScope.launch {
            authRepository.getCurrentUser().collect { user ->
                _uiState.update { it.copy(currentUser = user) }
                if (user != null) offerGuestData(user)
            }
        }
    }

    /**
     * Someone who was already signed in when the app started never sees the sign-in
     * screen, so wallets left without an owner by an older version are offered here, once.
     */
    private suspend fun offerGuestData(user: User) {
        try {
            if (user.isGuest || userPreferences.hasAnsweredMoveData(user.id)) return
            val count = claimGuestDataUseCase.countClaimableWallets()
            if (count > 0) {
                _uiState.update { it.copy(moveDataQuestion = MoveDataQuestion(count, user.email)) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Looking for guest data failed", e)
        }
    }

    /** The answer to "move this device's guest wallets to your account?". */
    fun onMoveDataAnswered(move: Boolean) {
        val state = _uiState.value
        val question = state.moveDataQuestion ?: return
        val userId = state.currentUser?.id ?: return
        if (question.isMoving) return

        _uiState.update { it.copy(moveDataQuestion = question.copy(isMoving = move, error = null)) }
        viewModelScope.launch {
            if (move) {
                claimGuestDataUseCase().onFailure { e ->
                    Log.w(TAG, "Moving guest data failed", e)
                    _uiState.update {
                        it.copy(moveDataQuestion = question.copy(isMoving = false, error = e.toUiText(R.string.move_data_failed)))
                    }
                    return@launch
                }
            }
            userPreferences.markMoveDataAnswered(userId)
            _uiState.update { it.copy(moveDataQuestion = null) }
        }
    }

    /** Loads the wallets again, for the "Try again" button after a failure. */
    fun refresh() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        reload.value++
    }

    private companion object {
        const val TAG = "WalletListViewModel"
    }
}

data class WalletListUiState(
    val wallets: List<Wallet> = emptyList(),
    val totalBalance: BigDecimal = BigDecimal.ZERO,
    val isLoading: Boolean = true,
    val error: UiText? = null,
    val currentUser: User? = null,
    val defaultCurrency: Currency? = null,
    /** Set while the user is asked about wallets created on this device without an account. */
    val moveDataQuestion: MoveDataQuestion? = null
)

data class MoveDataQuestion(
    val walletCount: Int,
    val email: String,
    val isMoving: Boolean = false,
    val error: UiText? = null
)
