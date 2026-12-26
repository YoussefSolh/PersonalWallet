package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.debitCardWalletId
import java.math.BigDecimal

/** What a bank can pay in a year, in percent. More would be a slip of the finger. */
val INTEREST_RATES: ClosedRange<BigDecimal> = BigDecimal.ZERO..BigDecimal(100)

/** Until the year 2200. A day further on would keep the app from ever asking again. */
private val SETTLED_DAYS = 0L..84_000L

/** Far more than the reminders of one card take up. */
private const val MAX_REMINDERS_LENGTH = 2_000

/**
 * The backup without rates and days that can't be, and without debit cards that don't belong to the account of a
 * transaction or a recurring one. The money is right without them, so nothing else is left out.
 */
fun BackupData.withSoundAccounts(): BackupData {
    val accountOf = debitCards.associate { it.id to it.walletId }
    return copy(
        wallets = wallets.map { wallet ->
            wallet.copy(
                interestRate = wallet.interestRate?.takeIf { it in INTEREST_RATES },
                interestDay = wallet.interestDay?.takeIf { it in CardTerms.DAYS },
                interestMonth = wallet.interestMonth?.takeIf { it in 1..12 },
                interestSettledUntil = wallet.interestSettledUntil?.takeIf { it in SETTLED_DAYS },
                cardReminders = wallet.cardReminders?.takeIf { it.length <= MAX_REMINDERS_LENGTH },
                openingOnBill = wallet.openingOnBill?.takeIf { it.signum() >= 0 }
            )
        },
        debitCards = debitCards.map { card -> card.copy(expiry = card.expiry?.takeIf(DebitCard::isExpiry)) },
        transactions = transactions.map {
            val isSound = it.debitCardId == null || it.debitCardWalletId != null && accountOf[it.debitCardId] == it.debitCardWalletId
            if (isSound) it else it.copy(debitCardId = null)
        },
        recurring = recurring.map {
            val isSound = it.debitCardId == null || it.debitCardWalletId != null && accountOf[it.debitCardId] == it.debitCardWalletId
            if (isSound) it else it.copy(debitCardId = null)
        }
    )
}
