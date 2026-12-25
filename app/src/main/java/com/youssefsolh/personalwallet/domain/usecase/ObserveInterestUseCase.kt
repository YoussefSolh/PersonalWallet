package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.Interest
import com.youssefsolh.personalwallet.domain.util.InterestOutlook
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.earnsInterest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** A savings account with its interest: what to expect, and what waits to be entered. The app never books it by itself. */
data class AccountInterest(val account: Wallet, val outlook: InterestOutlook)

class ObserveInterestUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository
) {
    /** Of one account. Null when it is no savings account with a rate. */
    suspend operator fun invoke(walletId: String, now: () -> Long = System::currentTimeMillis): Flow<AccountInterest?> =
        ofAccounts(now) { it.id == walletId }.map { it.singleOrNull() }

    /** Of every account that earns some. */
    suspend fun all(now: () -> Long = System::currentTimeMillis): Flow<List<AccountInterest>> = ofAccounts(now) { true }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun ofAccounts(now: () -> Long, isWanted: (Wallet) -> Boolean): Flow<List<AccountInterest>> =
        walletRepository.getAllWallets().map { wallets -> wallets.filter { it.earnsInterest && isWanted(it) } }
            .distinctUntilChanged()
            .flatMapLatest { accounts ->
                if (accounts.isEmpty()) flowOf(emptyList()) else combine(accounts.map { of(it, now) }) { it.filterNotNull() }
            }

    private suspend fun of(account: Wallet, now: () -> Long): Flow<AccountInterest?> = combine(
        transactionRepository.amounts(TransactionFilter(walletId = account.id)),
        transactionRepository.amounts(
            TransactionFilter(walletId = account.id, type = TransactionType.INCOME, categoryIds = setOf(DefaultCategories.INTEREST))
        )
    ) { amounts, interest ->
        val entered = interest.map { LocalDays.number(it.timestamp) }
        Interest.of(account, CardBills.changesOf(account.id, amounts), entered, LocalDays.number(now()))?.let { AccountInterest(account, it) }
    }
}
