package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import java.util.UUID

/** The entry that explains a balance which was changed by hand: income or an expense, but nothing that was earned or spent. */
fun balanceAdjustment(walletId: String, difference: BigDecimal): Transaction {
    val isIncrease = difference.signum() > 0
    return Transaction(
        id = UUID.randomUUID().toString(),
        amount = difference.abs(),
        type = if (isIncrease) TransactionType.INCOME else TransactionType.EXPENSE,
        // The category says what this is; the screens name it in the device's language
        description = "",
        categoryId = if (isIncrease) SystemCategories.ADJUSTMENT_INCOME else SystemCategories.ADJUSTMENT_EXPENSE,
        fromWalletId = if (isIncrease) null else walletId,
        toWalletId = if (isIncrease) walletId else null
    )
}
