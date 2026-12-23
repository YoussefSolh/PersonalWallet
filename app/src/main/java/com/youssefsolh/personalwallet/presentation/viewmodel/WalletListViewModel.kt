package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

@HiltViewModel
class WalletListViewModel @Inject constructor(
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val authRepository: AuthRepository,
    private val currencyRepository: CurrencyRepository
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
                // The signed-in user is tracked by its own collector
                _uiState.value = loaded.copy(currentUser = _uiState.value.currentUser)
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
            if (walletCurrency == null || wallet.currency == defaultCurrency.code) {
                // Wallet is already in default currency or currency not found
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
                _uiState.value = _uiState.value.copy(currentUser = user)
            }
        }
    }

    /** Loads the wallets again, for the "Try again" button after a failure. */
    fun refresh() {
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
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
    val defaultCurrency: Currency? = null
)
