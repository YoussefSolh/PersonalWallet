package com.youssefsolh.personalwallet.presentation.viewmodel

import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import java.math.BigDecimal

/**
 * Reads the amount in a form, in a currency with [decimals] decimals.
 *
 * [stored] is the amount the form was filled with, in the same currency. While nobody changes it,
 * it stays exactly what it is: it can have more decimals than can be typed, from before its
 * currency was set to fewer, and nobody should get an error for what they did not touch.
 */
internal fun readAmount(text: String, decimals: Int, stored: BigDecimal? = null): MoneyParser.Result =
    if (stored != null && text == MoneyFormatter.plain(stored, decimals)) {
        MoneyParser.Result.Ok(stored)
    } else {
        MoneyParser.parsePlain(text, decimals)
    }
