package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.CardPlans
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
    /** Another one for each day, so that a bill comes back after it was cleared. */
    val key: String get() = "${bill.key}/$day"
}

/**
 * Which bills of credit cards have to be mentioned, for the notifications of the phone and for the list in the app.
 * There is one for each card: it is paid as a whole.
 */
class CardRemindersUseCase @Inject constructor(
    private val observeCard: ObserveCardUseCase,
    private val transactionRepository: TransactionRepository,
    private val settings: ReminderStore,
    private val alerts: AlertStore,
    private val plans: CardPlans
) {
    /** For the list in the app. Follows every change. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(now: () -> Long): Flow<List<MentionedBill>> =
        combine(observeCard.observeStandings(now), settings.settings, plans.observe(), alerts.marks) { standings, settings, plans, marks ->
            Known(standings, settings.card, plans, marks)
        }.mapLatest { known -> known.mentioned { true } }

    /** What a notification has to say today: what belongs to one of these [days], the last of which is today. */
    suspend fun notified(now: Long, days: LongRange): List<Reminder.CardBill> {
        val known = Known(observeCard.standings(now), settings.settings.first().card, plans.observe().first(), alerts.marks.first())
        return known.mentioned { it.onPhone && it.day in days }
            // Who has cleared it in the app this morning knows about it
            .filter { it.key !in known.marks.cleared }
            .map { it.bill }
    }

    private class Known(
        val standings: List<Pair<Wallet, CardStanding>>,
        val general: CardReminderPlan,
        val plans: Map<String, String>,
        val marks: AlertMarks
    )

    private suspend fun Known.mentioned(counts: (Mention) -> Boolean): List<MentionedBill> = standings.mapNotNull { (card, standing) ->
        val plan = CardReminderPlan.from(plans[card.id]) ?: general
        val made = standing.bills.filter { it.isMade(standing.today) }
        made.filterNot { isAnswered(Reminder.CardBill.keyOf(card.id, it.closingDay)) }
            .mapNotNull { bill ->
                val putOffTo = marks.putOff[Reminder.CardBill.keyOf(card.id, bill.closingDay)]
                CardReminderDays.of(bill, plan, standing.today, putOffTo).filter(counts).maxOfOrNull { it.day }?.let { bill to it }
            }
            // On the same day the newer one, which speaks of what is open from before as well
            .maxWithOrNull(compareBy({ (_, day) -> day }, { (bill, _) -> bill.closingDay }))
            ?.let { (bill, day) ->
                val open = made.filter { it.closingDay <= bill.closingDay }.fold(BigDecimal.ZERO) { sum, it -> sum + it.open }
                MentionedBill(
                    bill = Reminder.CardBill(
                        card = card,
                        amount = open,
                        closingDay = bill.closingDay,
                        date = bill.dueDay?.let { LocalDays.start(it) },
                        daysLeft = bill.dueDay?.let { (it - standing.today).toInt() },
                        kind = plan.kind
                    ),
                    day = day
                )
            }
    }

    /** Only as long as the transfer is there: when it is deleted or undone, the bill is open again. */
    private suspend fun Known.isAnswered(billKey: String): Boolean =
        marks.answered[billKey]?.let { transactionRepository.getTransactionById(it) != null } == true
}
