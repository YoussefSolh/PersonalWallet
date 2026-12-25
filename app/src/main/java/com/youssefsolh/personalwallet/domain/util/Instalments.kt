package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import java.math.BigDecimal
import java.math.RoundingMode

/** A purchase that is paid in equal parts. [last] is a little more when the amount can't be divided. */
data class Instalments(val each: BigDecimal, val last: BigDecimal, val months: Int) {
    val isEven: Boolean get() = each.compareTo(last) == 0

    companion object {
        /** One is no instalment, and more than eight years no purchase with a card. */
        val MONTHS = 2..99

        /** Null when there would not be even the smallest coin for each month. The parts always add up to [total]. */
        fun of(total: BigDecimal, months: Int, decimals: Int): Instalments? {
            if (months !in MONTHS) return null
            // Rounded down, so that something is always left for the last one
            val each = total.divide(BigDecimal(months), decimals, RoundingMode.DOWN)
            return if (each.signum() <= 0) null else Instalments(each, total - each * BigDecimal(months - 1), months)
        }
    }
}

/** Without a sum that its dates can't add up to. Then it is a recurring transaction like any other. */
fun RecurringTransaction.withSoundInstalments(): RecurringTransaction = if (hasSoundInstalments) this else copy(instalmentTotal = null)

/** The backup without days that no month has, and without limits and sums that can't be. A file can say anything. */
fun BackupData.withSoundCards(): BackupData = copy(
    wallets = wallets.map { wallet ->
        wallet.copy(
            creditLimit = wallet.creditLimit?.takeIf { it.signum() > 0 },
            statementDay = wallet.statementDay?.takeIf { it in CardTerms.DAYS },
            dueDay = wallet.dueDay?.takeIf { it in CardTerms.DAYS }
        )
    },
    recurring = recurring.map { it.withSoundInstalments() }
)
