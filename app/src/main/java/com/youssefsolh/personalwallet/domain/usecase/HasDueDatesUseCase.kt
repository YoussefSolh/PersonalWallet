package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.isCard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/** Whether there is anything that has to be paid on a certain day, so that a reminder of it makes sense. */
class HasDueDatesUseCase @Inject constructor(
    private val wallets: WalletRepository,
    private val rules: RecurringTransactionRepository
) {
    suspend operator fun invoke(): Flow<Boolean> = combine(wallets.getAllWallets(), rules.getAll()) { wallets, rules ->
        wallets.any { it.isCard } || rules.any { it.type == TransactionType.EXPENSE && !it.isPaused && !it.hasEnded }
    }.distinctUntilChanged()
}
