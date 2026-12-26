package com.youssefsolh.personalwallet.presentation.shortfall

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.left.name
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.math.BigDecimal
import java.util.Locale

/** What runs short: "Everyday account may fall below zero". */
fun shortfallTitle(shortfall: Shortfall): UiText = when (val subject = shortfall.subject) {
    is Shortfall.Subject.Account ->
        uiText(if (shortfall.level == Shortfall.Level.ZERO) R.string.short_zero else R.string.short_low, subject.wallet.name)
    is Shortfall.Subject.Everyday -> uiText(R.string.short_everyday, subject.currency)
}

/** What is missing and by when, and what is planned that day. Notifications write amounts themselves, with [money]. */
fun shortfallLines(
    shortfall: Shortfall,
    locale: Locale = Locale.getDefault(Locale.Category.FORMAT),
    money: (BigDecimal, MoneyUnit) -> UiText = UiText::Money
): List<UiText> {
    fun date(day: Long) = formatDate(LocalDays.start(day), locale)
    fun amount(amount: BigDecimal) = money(amount, shortfall.subject.unit).let { if (shortfall.isAbout) uiText(R.string.forecast_about, it) else it }
    return listOfNotNull(
        uiText(
            if (shortfall.level == Shortfall.Level.ZERO) R.string.short_missing else R.string.short_missing_low,
            date(shortfall.day), amount(shortfall.missing)
        ),
        shortfall.worst?.let { uiText(R.string.short_worst, date(it.day), amount(it.amount)) },
        shortfall.causes.takeIf { it.isNotEmpty() }?.let { causes -> uiText(R.string.short_cause, UiText.Listed(causes.map { it.planned.name })) }
    )
}
