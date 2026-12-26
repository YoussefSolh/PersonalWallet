package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/** The interest of an account that was paid on a [day] is settled. [before] is until when it was before, for undoing it. */
data class AnsweredInterest(val walletId: String, val day: Long, val before: Long?) {
    companion object {
        fun of(account: Wallet, day: Long) = AnsweredInterest(account.id, day, account.interestSettledUntil)
    }
}

/** The user says that interest is in the account already. Nothing is booked, and the app does not ask for it again. */
class AnswerInterestUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(account: Wallet, day: Long): Result<AnsweredInterest> = resultOf {
        AnsweredInterest.of(account, day).also { transactionRunner.runInTransaction { walletRepository.settle(it) } }
    }

    suspend fun undo(answered: AnsweredInterest): Result<Unit> = resultOf { transactionRunner.runInTransaction { walletRepository.ask(answered) } }
}

internal suspend fun WalletRepository.settle(answered: AnsweredInterest) {
    val account = getWalletById(answered.walletId) ?: return
    updateWallet(account.copy(interestSettledUntil = answered.day, updatedAt = System.currentTimeMillis()))
}

/** Asks again, unless a later answer has come since. */
internal suspend fun WalletRepository.ask(answered: AnsweredInterest) {
    val account = getWalletById(answered.walletId)?.takeIf { it.interestSettledUntil == answered.day } ?: return
    updateWallet(account.copy(interestSettledUntil = answered.before, updatedAt = System.currentTimeMillis()))
}
