package com.youssefsolh.personalwallet.domain.util

/**
 * How much there is room for. The forms, the calculations and the reading of backups all go by
 * these limits, so the app can always read what it has written.
 */
object Limits {
    /** Characters in the name of a wallet, a category, a currency or a person. */
    const val NAME_LENGTH = 200

    /** Characters in what the user writes about a transaction or a debt. */
    const val DESCRIPTION_LENGTH = 5_000

    /** Characters in a tag. */
    const val TAG_LENGTH = 30

    /** Tags that one transaction can have. */
    const val TAGS = 10

    /** Characters in the symbol of a currency, which stands next to every amount. */
    const val SYMBOL_LENGTH = 20

    /** Rounds of a savings circle. A restore brings a larger number down to this. */
    const val CIRCLE_ROUNDS = 1_000

    /** Payments of a loan: a hundred years with one every month. */
    const val LOAN_PAYMENTS = 1_200

    /** What a loan can cost, in percent a year. In some countries and shops it is several hundred. */
    const val RATE_PER_YEAR = 10_000

    /** Digits before the decimal point of a number that is typed in. */
    const val TYPED_DIGITS = 15

    /** The same for a number that is stored. It may have a few more, because amounts are added up and converted. */
    const val STORED_DIGITS = 18

    /** Digits after the decimal point of a number that is stored. A low exchange rate needs many. */
    const val STORED_DECIMALS = 40
}

/** The first [length] characters. An emoji, which counts as two, is never cut in half. */
fun String.cutTo(length: Int): String = when {
    this.length <= length -> this
    this[length - 1].isHighSurrogate() -> take(length - 1)
    else -> take(length)
}
