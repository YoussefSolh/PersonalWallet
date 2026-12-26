package com.youssefsolh.personalwallet.domain.receipt

import java.math.BigDecimal

/** What a receipt says about the purchase. What isn't clear is left out. */
data class ReadReceipt(
    /** What was paid in the end, in [currency]. */
    val amount: BigDecimal? = null,
    val currency: String,
    /** Other numbers on the receipt add up to the amount, or it comes from a code made for reading. */
    val isProven: Boolean = false,
    /** The number of the day of the purchase, see [com.youssefsolh.personalwallet.domain.util.LocalDays]. */
    val day: Long? = null
) {
    val isEmpty: Boolean get() = amount == null && day == null
}

/** What has to be known to read a receipt. */
data class ReceiptContext(
    /** The number of today. */
    val today: Long,
    /** The currency of the wallet that is paid from. */
    val currency: String,
    val decimals: Int,
    /** Whether 3/4 can be the 4th of March where the user is. */
    val mayBeMonthFirst: Boolean = false
)
