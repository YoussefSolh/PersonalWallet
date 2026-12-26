package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/** Gives a credit card a plan of its own for reminders, or takes it away again. */
class SetCardPlanUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRunner: TransactionRunner
) {
    /** [change] gets the card's own plan as it is now, or null when it goes along with all others, and so does its result. */
    suspend operator fun invoke(cardId: String, change: (CardReminderPlan?) -> CardReminderPlan?): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val card = walletRepository.getWalletById(cardId)?.takeIf { it.isCard }
                ?: throw DomainException(DomainError.WALLET_NOT_FOUND)
            val plan = change(CardReminderPlan.from(card.cardReminders))
            walletRepository.updateWallet(card.copy(cardReminders = plan?.toText(), updatedAt = System.currentTimeMillis()))
        }
    }
}
