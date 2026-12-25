package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.isLow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** The accounts with less in them than the user wants to have there. The one that lacks the largest share of it comes first. */
class ObserveLowBalancesUseCase @Inject constructor(private val walletRepository: WalletRepository) {

    suspend operator fun invoke(): Flow<List<Wallet>> = walletRepository.getAllWallets()
        .map { wallets -> wallets.filter { it.isLow }.sortedBy { it.balance.toDouble() / (it.lowBalance?.toDouble() ?: 1.0) } }
        .distinctUntilChanged()
}
