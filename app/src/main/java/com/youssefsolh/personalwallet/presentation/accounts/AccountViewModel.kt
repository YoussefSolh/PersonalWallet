package com.youssefsolh.personalwallet.presentation.accounts

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.domain.usecase.AccountInterest
import com.youssefsolh.personalwallet.domain.usecase.CardOfAccount
import com.youssefsolh.personalwallet.domain.usecase.ObserveAccountCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveInterestUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the page of an account shows besides its balance. */
data class AccountDetails(
    val interest: AccountInterest? = null,
    val cards: List<CardOfAccount> = emptyList(),
    val today: Long = LocalDays.number(System.currentTimeMillis())
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val observeInterest: ObserveInterestUseCase,
    private val observeCards: ObserveAccountCardsUseCase
) : ViewModel() {

    private val _details = MutableStateFlow(AccountDetails())
    val details: StateFlow<AccountDetails> = _details.asStateFlow()

    /** The account, and how often its page was shown. */
    private val shown = MutableStateFlow<Pair<String, Int>?>(null)

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    init {
        observe()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe() {
        viewModelScope.launch {
            shown.filterNotNull().flatMapLatest { (walletId, _) -> detailsOf(walletId) }.collect { _details.value = it }
        }
    }

    private fun detailsOf(walletId: String): Flow<AccountDetails> = flow {
        emitAll(
            combine(observeInterest(walletId, now), observeCards(walletId, now)) { interest, cards ->
                AccountDetails(interest, cards, LocalDays.number(now()))
            }
        )
    }.catch { e ->
        // The page still has the balance and the transactions
        Log.w("AccountViewModel", "Reading the details of an account failed", e)
        emit(AccountDetails())
    }

    /** The page came to the front. Since the last time a new day may have begun. */
    fun onShown(walletId: String) = shown.update { walletId to (it?.second ?: 0) + 1 }
}
