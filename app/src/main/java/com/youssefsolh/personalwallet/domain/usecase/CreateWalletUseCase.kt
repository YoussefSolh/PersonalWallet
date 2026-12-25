package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.asCard
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** With the terms of a [CardTerms] it is a credit card, and what is owed is a balance below zero. */
class CreateWalletUseCase @Inject constructor(
    private val walletRepository: WalletRepository
) {
    suspend operator fun invoke(name: String, initialBalance: BigDecimal, currency: String, isInTotal: Boolean = true, card: CardTerms? = null) {
        val wallet = Wallet(
            id = UUID.randomUUID().toString(),
            name = name,
            balance = initialBalance,
            openingBalance = initialBalance,
            currency = currency,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            isInTotal = isInTotal
        )
        walletRepository.insertWallet(if (card == null) wallet else wallet.asCard(card))
    }
}
