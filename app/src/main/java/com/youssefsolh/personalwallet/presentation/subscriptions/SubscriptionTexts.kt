package com.youssefsolh.personalwallet.presentation.subscriptions

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.subscriptions.Subscriptions
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.math.BigDecimal
import java.util.Locale

/** When the free trial ends, and what it costs after that. */
fun trialText(lastDay: Long, price: UiText, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): UiText =
    uiText(R.string.subs_trial_then, formatDate(LocalDays.start(lastDay), locale), price)

/** What all of them cost in the main currency: "about $42.50 per month". */
@Composable
internal fun costText(@StringRes period: Int, amount: BigDecimal, subscriptions: Subscriptions): String {
    val money = formatMoney(amount, subscriptions.unit)
    return stringResource(period, if (subscriptions.isAbout) stringResource(R.string.forecast_about, money) else money)
}
