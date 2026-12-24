package com.youssefsolh.personalwallet.presentation.goals

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import java.math.BigDecimal

/*
 * How the screens of the savings goals write amounts and dates.
 */

/** An amount in the currency of this wallet or goal. */
internal fun Wallet.money(amount: BigDecimal): String = formatMoney(amount, unit)

internal fun Currency.money(amount: BigDecimal): String = formatMoney(amount, unit)

/** A date that stays on one line where the text around it wraps. */
internal fun dateInText(millis: Long): String = formatDate(millis).replace(' ', '\u00A0')
