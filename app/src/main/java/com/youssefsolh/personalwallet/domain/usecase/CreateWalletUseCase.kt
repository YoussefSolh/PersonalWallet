package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.asAccount
import com.youssefsolh.personalwallet.domain.model.asCard
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.watchedSince
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** With [CardTerms] it is a credit card, and what is owed is a balance below zero. [AccountTerms] say more about any other one. */
class CreateWalletUseCase @Inject constructor(
    private val walletRepository: WalletRepository
) {
    suspend operator fun invoke(
        name: String,
        initialBalance: BigDecimal,
        currency: String,
        isInTotal: Boolean = true,
        card: CardTerms? = null,
        account: AccountTerms? = null
    ) {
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
        walletRepository.insertWallet(
            when {
                card != null -> wallet.asCard(card)
                account != null -> wallet.asAccount(account).watchedSince(LocalDays.number(wallet.createdAt), before = null)
                else -> wallet
            }
        )
    }
}
