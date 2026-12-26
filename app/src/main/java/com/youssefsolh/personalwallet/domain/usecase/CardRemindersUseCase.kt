package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.util.CardReminderDays
import com.youssefsolh.personalwallet.domain.util.CardStanding
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Mention
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import java.math.BigDecimal
import javax.inject.Inject

/** A bill of a card, and the day on which it was mentioned last. */
data class MentionedBill(val bill: Reminder.CardBill, val day: Long) {
    /** Another one for each day, so that a bill comes back after it was cleared, and another one for what is left of it. */
    val key: String get() = "${bill.key}/$day" + if (bill.isRest) "/rest" else ""
}

/**
 * Which bills of credit cards have to be mentioned, for the notifications of the phone and for the list in the app.
 * There is one for each card: it is paid as a whole.
 */
class CardRemindersUseCase @Inject constructor(
    private val observeCard: ObserveCardUseCase,
    private val transactionRepository: TransactionRepository,
    private val settings: ReminderStore,
    private val alerts: AlertStore
) {
    /** For the list in the app. Follows every change. The day is the one on which something changes, whatever it is. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(now: () -> Long): Flow<List<MentionedBill>> =
        combine(observeCard.observeAll(), settings.settings, alerts.marks) { cards, settings, marks ->
            Known(cards.map { it.card to it.standingOn(now()) }, settings.card, marks)
        }.mapLatest { known -> known.mentioned { true } }

    /** What a notification has to say today: what belongs to one of these [days], the last of which is today. */
    suspend fun notified(now: Long, days: LongRange): List<Reminder.CardBill> {
        val known = Known(observeCard.standings(now), settings.settings.first().card, alerts.marks.first())
        // Who has cleared it in the app this morning knows about it
        return known.mentioned(known.marks.cleared) { it.onPhone && it.day in days }.map { it.bill }
    }

    private class Known(
        val standings: List<Pair<Wallet, CardStanding>>,
        val general: CardReminderPlan,
        val marks: AlertMarks
    )

    /** Without those whose key is in [known]. */
    private suspend fun Known.mentioned(known: Set<String> = emptySet(), counts: (Mention) -> Boolean): List<MentionedBill> =
        standings.mapNotNull { (card, standing) ->
            val plan = CardReminderPlan.from(card.cardReminders) ?: general
            val made = standing.bills.filter { it.isMade(standing.today) }
            made.mapNotNull { bill ->
                val billKey = Reminder.CardBill.keyOf(card.id, bill.closingDay)
                val answeredOn = answeredOn(billKey)
                CardReminderDays.of(bill, plan, standing.today, marks.putOff[billKey], answeredOn).filter(counts).maxOfOrNull { it.day }?.let { day ->
                    val open = made.filter { it.closingDay <= bill.closingDay }.fold(BigDecimal.ZERO) { sum, it -> sum + it.open }
                    MentionedBill(
                        bill = Reminder.CardBill(
                            card = card,
                            amount = open,
                            closingDay = bill.closingDay,
                            date = bill.dueDay?.let { LocalDays.start(it) },
                            daysLeft = bill.dueDay?.let { (it - standing.today).toInt() },
                            kind = plan.kind,
                            isRest = answeredOn != null
                        ),
                        day = day
                    )
                }
            }
                .filter { it.key !in known }
                // On the same day the newer one, which speaks of what is open from before as well
                .maxWithOrNull(compareBy({ it.day }, { it.bill.closingDay }))
        }

    /**
     * The day on which a payment was written down as an answer to the bill, whatever day the user has given it. Only as long
     * as the transfer is there: when it is deleted or undone, the bill is as open as before.
     */
    private suspend fun Known.answeredOn(billKey: String): Long? =
        marks.answered[billKey]?.let { transactionRepository.getTransactionById(it) }?.let { LocalDays.number(it.createdAt) }
}
