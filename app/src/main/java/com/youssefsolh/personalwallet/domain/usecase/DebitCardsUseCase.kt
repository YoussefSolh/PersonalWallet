package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.canHaveDebitCards
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/**
 * The debit cards. They have no money of their own, so nothing here changes a balance: deleting one leaves its
 * transactions in the account, and they still name it.
 */
class DebitCardsUseCase @Inject constructor(
    private val cardRepository: DebitCardRepository,
    private val walletRepository: WalletRepository,
    private val transactionRunner: TransactionRunner
) {
    /** Those there are, the oldest first. The card of a wallet that has become a credit card waits until it is an account again. */
    suspend fun observe(): Flow<List<DebitCard>> =
        combine(cardRepository.getAllIncludingDeleted(), walletRepository.getAllWallets()) { cards, wallets ->
            val accounts = wallets.filter { it.canHaveDebitCards }.map { it.id }.toSet()
            cards.filter { !it.isDeleted && it.walletId in accounts }
        }

    /** Those that something new can be paid with. */
    suspend fun usable(): List<DebitCard> = observe().first().filter { it.isUsable }

    suspend fun find(id: String): DebitCard? = cardRepository.getEvenIfDeleted(id)?.takeUnless { it.isDeleted }

    suspend fun add(walletId: String, name: String, expiry: Int?): Result<DebitCard> = resultOf {
        transactionRunner.runInTransaction {
            if (walletRepository.getWalletById(walletId)?.canHaveDebitCards != true) {
                throw DomainException(DomainError.WALLET_NOT_FOUND, "No such account")
            }
            DebitCard(id = UUID.randomUUID().toString(), walletId = walletId, name = name, expiry = expiry).also { cardRepository.insert(it) }
        }
    }

    suspend fun edit(id: String, name: String, expiry: Int?, isActive: Boolean): Result<Unit> = change(id) {
        it.copy(name = name, expiry = expiry, isActive = isActive)
    }

    suspend fun delete(id: String): Result<Unit> = change(id) { it.copy(isDeleted = true) }

    /** Brings one back that was deleted, unless its account has gone since. */
    suspend fun putBack(id: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val card = cardRepository.getEvenIfDeleted(id)
            if (card == null || walletRepository.getWalletById(card.walletId) == null) {
                throw DomainException(DomainError.WALLET_NOT_FOUND, "The account is gone")
            }
            cardRepository.update(card.copy(isDeleted = false, updatedAt = System.currentTimeMillis()))
        }
    }

    private suspend fun change(id: String, change: (DebitCard) -> DebitCard): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val card = find(id) ?: throw DomainException(DomainError.DEBIT_CARD_NOT_FOUND, "This card no longer exists")
            cardRepository.update(change(card).copy(updatedAt = System.currentTimeMillis()))
        }
    }
}
