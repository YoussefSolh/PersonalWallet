package com.youssefsolh.personalwallet.presentation.alerts

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.CardRemindersUseCase
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Tells on Home that the bill of a credit card has to be paid. A new bill that is not due for long is only behind the bell. */
class CardBillNotice @Inject constructor(
    private val cardReminders: CardRemindersUseCase,
    private val store: AlertStore
) : HomeNoticeSource {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** The one that is due first. */
    private fun urgent(): Flow<Alert?> = combine(cardReminders.observe(now), store.marks) { bills, marks ->
        bills.filter { it.key !in marks.cleared && (it.bill.daysLeft ?: Int.MAX_VALUE) <= SOON }
            .minByOrNull { it.bill.daysLeft ?: Int.MAX_VALUE }
            ?.let { Alert(it.key, it.day, Alert.Subject.CardBill(it.bill)) }
    }

    override fun observe(): Flow<HomeNotice?> = urgent().map { alert ->
        val bill = (alert?.subject as? Alert.Subject.CardBill)?.bill ?: return@map null
        HomeNotice(
            importance = HomeNotice.Importance.DUE,
            title = alert.title,
            text = dueText(bill.date ?: return@map null, bill.daysLeft ?: return@map null),
            actionLabel = uiText(R.string.card_pay_bill),
            destination = PayCardRoute(bill.card.id, bill.closingDay)
        )
    }

    /** Closed on Home, it is cleared in the list as well. It comes back on the next day of the card's plan. */
    override suspend fun onDismissed() {
        urgent().first()?.let { store.clear(listOf(it.key)) }
    }

    private companion object {
        const val SOON = 7
    }
}
