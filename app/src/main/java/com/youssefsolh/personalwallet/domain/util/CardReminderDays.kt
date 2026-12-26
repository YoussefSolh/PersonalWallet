package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.NewBill

/** One day on which a bill is mentioned. In the app always, and [onPhone] also with a notification. */
data class Mention(val day: Long, val onPhone: Boolean)

/**
 * On which days the bill of a credit card is mentioned. Days are numbers, see [LocalDays], so neither the clocks nor the
 * time zone can move or repeat one.
 *
 * - Never before the bill is made, because until then nobody knows how much it will be. An earlier day falls on the
 *   first one after that.
 * - Never when it is paid.
 * - Once more on the day after the due date, or every day from then on if the user wants that.
 * - Of what is left after a payment that was less than the bill, the phone tells once, on the due date: it can cost a fee,
 *   but the user has just dealt with it.
 */
object CardReminderDays {

    /** Those up to [today], in no particular order. [putOffTo] is the day the user has asked for with "Remind me tomorrow". [isRest] when a part of the bill was paid as an answer to it. */
    fun of(bill: CardBill, plan: CardReminderPlan, today: Long, putOffTo: Long? = null, isRest: Boolean = false): List<Mention> {
        if (!plan.isOn || bill.isPaid || !bill.isMade(today)) return emptyList()
        val isNotified = plan.kind != AlertKind.IN_APP
        val firstDay = bill.closingDay + 1
        return buildList {
            if (plan.newBill != NewBill.NOTHING) add(Mention(firstDay, isNotified && !isRest && plan.newBill == NewBill.NOTIFY))
            bill.dueDay?.let { due ->
                plan.daysBefore.forEach { add(Mention(maxOf(due - it, firstDay), isNotified && !isRest)) }
                add(Mention(due + 1, isNotified && !isRest))
                if (plan.untilPaid && !isRest && today > due) add(Mention(today, isNotified))
                // Also when the user has chosen other days only
                if (isRest) add(Mention(maxOf(due, firstDay), isNotified))
            }
            // It stays in the list, whatever days the user has chosen
            if (isRest) add(Mention(firstDay, onPhone = false))
            putOffTo?.let { add(Mention(it, isNotified)) }
        }.filter { it.day <= today }
    }
}
