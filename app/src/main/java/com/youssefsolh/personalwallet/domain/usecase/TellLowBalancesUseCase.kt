package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Finds the accounts to tell of because there is less in them than the user wants to have there. Each is told of once, and
 * again only after there was enough in it when the app looked, which it does once a day.
 */
class TellLowBalancesUseCase @Inject constructor(
    private val observeLowBalances: ObserveLowBalancesUseCase,
    private val alerts: AlertStore
) {
    /** [tell] returns whether it could be told. As long as it could not, or while [isOn] is false, it stays news. */
    suspend operator fun invoke(isOn: Boolean, tell: suspend (List<Wallet>) -> Boolean) {
        val low = observeLowBalances().first()
        val marks = alerts.marks.first()
        val lowIds = low.map { it.id }.toSet()
        // Who has cleared it in the app knows about it
        val known = lowIds.filterTo(mutableSetOf()) { it in marks.toldLow || LowBalanceAlerts.keyOf(it) in marks.cleared }
        val news = low.filter { it.id !in known }
        if (isOn && news.isNotEmpty() && tell(news)) known += news.map { it.id }
        if (known != marks.toldLow) alerts.setToldLow(known)
    }
}
