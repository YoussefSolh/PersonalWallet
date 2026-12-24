package com.youssefsolh.personalwallet.presentation.goals

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * How the screens of the savings goals write and read amounts and dates.
 */

/** An amount in the currency of this wallet or goal. */
internal fun Wallet.money(amount: BigDecimal): String = formatMoney(amount, currencySymbol)

internal fun Currency.money(amount: BigDecimal): String = formatMoney(amount, symbol)

/** An amount as the text of a field. */
internal fun fieldText(amount: BigDecimal): String = amount.setScale(2, RoundingMode.HALF_UP).toPlainString()

/** Reads the text of a field. */
internal fun readAmount(text: String, allowZero: Boolean = false): MoneyParser.Result =
    MoneyParser.parse(text, allowZero = allowZero)

/** A date that stays on one line where the text around it wraps. */
internal fun dateInText(millis: Long): String = formatDate(millis).replace(' ', '\u00A0')
