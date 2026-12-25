package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

/** A wallet whose balance is not what its starting balance and its transactions add up to. */
data class BalanceMismatch(
    val wallet: Wallet,
    /** What the history says the balance is. */
    val calculated: BigDecimal
)

/**
 * Adds up the history of every wallet and compares it with the stored balance.
 *
 * Every change of a balance is written together with its transaction, so the two can only
 * differ after a fault in the app or a damaged file. The user then decides which one is right.
 */
class CheckBalancesUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(): Result<List<BalanceMismatch>> = resultOf {
        // One look at the database, so that nothing is saved between the two reads
        transactionRunner.runInTransaction {
            val changes = transactionRepository.amounts(TransactionFilter()).first().changesByWallet()
            walletRepository.getAllWallets().first().mapNotNull { wallet ->
                val calculated = wallet.openingBalance + (changes[wallet.id] ?: BigDecimal.ZERO)
                if (calculated.compareTo(wallet.balance) == 0) null else BalanceMismatch(wallet, calculated)
            }
        }
    }

    /** The history is right: the wallet gets the balance it adds up to. */
    suspend fun useHistory(walletId: String): Result<Unit> = correct(walletId) { wallet, unexplained ->
        wallet.copy(balance = (wallet.balance - unexplained).requireStorable())
    }

    /** The balance is right: what the history can't explain was there from the start. */
    suspend fun keepBalance(walletId: String): Result<Unit> = correct(walletId) { wallet, unexplained ->
        wallet.copy(openingBalance = (wallet.openingBalance + unexplained).requireStorable())
    }

    private suspend fun correct(walletId: String, change: (Wallet, BigDecimal) -> Wallet): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val wallet = walletRepository.getWalletById(walletId)
                ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")
            val changes = transactionRepository.amounts(TransactionFilter(walletId = walletId)).first().changesByWallet()
            val unexplained = wallet.balance - wallet.openingBalance - (changes[walletId] ?: BigDecimal.ZERO)
            if (unexplained.signum() != 0) {
                walletRepository.updateWallet(change(wallet, unexplained).copy(updatedAt = System.currentTimeMillis()))
            }
        }
    }
}
