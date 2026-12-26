package com.youssefsolh.personalwallet.presentation.alerts

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.domain.usecase.CardBillAlerts
import com.youssefsolh.personalwallet.domain.usecase.InterestAlerts
import com.youssefsolh.personalwallet.domain.usecase.LowBalanceAlerts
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

/**
 * Tells on Home what is important enough of the list behind the bell. Closed there, it is cleared in the list as well,
 * and comes back for the same reasons.
 */
abstract class AlertNotice(private val source: AlertSource, private val store: AlertStore) : HomeNoticeSource {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** Null for what can wait in the list. */
    protected abstract fun noticeOf(alert: Alert): HomeNotice?

    /** The one to begin with. */
    protected open fun first(alerts: List<Alert>): Alert? = alerts.firstOrNull()

    private fun shown(): Flow<Alert?> = combine(source.observe(now), store.marks) { alerts, marks ->
        first(alerts.filter { it.key !in marks.cleared && noticeOf(it) != null })
    }

    override fun observe(): Flow<HomeNotice?> = shown().map { alert -> alert?.let(::noticeOf) }

    override suspend fun onDismissed() {
        shown().first()?.let { store.clear(listOf(it.key)) }
    }
}

/** The bill of a credit card that has to be paid. A new bill that is not due for long is only behind the bell. */
class CardBillNotice @Inject constructor(source: CardBillAlerts, store: AlertStore) : AlertNotice(source, store) {

    override fun first(alerts: List<Alert>): Alert? = alerts.minByOrNull { it.bill?.daysLeft ?: Int.MAX_VALUE }

    private val Alert.bill get() = (subject as? Alert.Subject.CardBill)?.bill

    override fun noticeOf(alert: Alert): HomeNotice? {
        val bill = alert.bill ?: return null
        val date = bill.date ?: return null
        val daysLeft = bill.daysLeft?.takeIf { it <= SOON } ?: return null
        return HomeNotice(
            importance = HomeNotice.Importance.DUE,
            title = alert.title,
            text = dueText(date, daysLeft),
            actionLabel = uiText(R.string.card_pay_bill),
            destination = PayCardRoute(bill.card.id, bill.closingDay)
        )
    }

    private companion object {
        const val SOON = 7
    }
}

/** An account with less in it than the user wants to have there. */
class LowBalanceNotice @Inject constructor(source: LowBalanceAlerts, store: AlertStore) : AlertNotice(source, store) {
    override fun noticeOf(alert: Alert): HomeNotice? = (alert.subject as? Alert.Subject.LowBalance)?.let {
        HomeNotice(
            importance = HomeNotice.Importance.DUE,
            title = alert.title,
            text = alert.lines(now()).last(),
            actionLabel = uiText(R.string.notice_bills_action),
            destination = alert.destination
        )
    }
}

/** Interest that can be entered. Nothing bad happens to whoever does that later. */
class InterestNotice @Inject constructor(source: InterestAlerts, store: AlertStore) : AlertNotice(source, store) {
    override fun noticeOf(alert: Alert): HomeNotice? = (alert.subject as? Alert.Subject.Interest)?.let {
        HomeNotice(
            importance = HomeNotice.Importance.HINT,
            title = alert.title,
            text = alert.lines(now()).first(),
            actionLabel = uiText(R.string.interest_enter),
            destination = alert.destination
        )
    }
}
