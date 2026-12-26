package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.hasSoundParts
import java.math.BigDecimal

/** Room for every number that [isStorable], with its sign and its decimal point. */
private const val MAX_TEXT_LENGTH = 64

/**
 * Reads a number that comes from outside the app: from a backup or from the rates service.
 *
 * With an exponent, a few characters can stand for a number with more digits than anybody can
 * work with. So its size is looked at here, before anything is calculated with it.
 *
 * Fails with an IllegalArgumentException when the text is no number, or not one of a usable size.
 */
fun parseOutsideNumber(text: String): BigDecimal {
    require(text.length <= MAX_TEXT_LENGTH) { "The number is too long" }
    return BigDecimal(text).also { require(it.isStorable()) { "The number is too large or has too many decimals" } }
}

/** Whether [parseOutsideNumber] takes the number again once it has been written to a backup. */
fun BigDecimal.isStorable(): Boolean =
    precision().toLong() - scale() <= Limits.STORED_DIGITS && scale() <= Limits.STORED_DECIMALS

/** For numbers the app has calculated, before they are saved: sums and converted amounts can outgrow what was typed. */
fun BigDecimal.requireStorable(): BigDecimal {
    if (!isStorable()) throw DomainException(DomainError.AMOUNT_TOO_LARGE, "A calculated number is too large to store")
    return this
}

fun Transaction.requireStorable(): Transaction {
    listOfNotNull(amount, destinationAmount, amountInDefaultCurrency, exchangeRate, sharedTotal).forEach { it.requireStorable() }
    // The form sees to that. Without it a report would show another sum than the wallets
    check(hasSoundParts) { "The parts do not make up the transaction" }
    return this
}
