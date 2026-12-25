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
 */
object CardReminderDays {

    /** Those up to [today], in no particular order. [putOffTo] is the day the user has asked for with "Remind me tomorrow". */
    fun of(bill: CardBill, plan: CardReminderPlan, today: Long, putOffTo: Long? = null): List<Mention> {
        if (!plan.isOn || bill.isPaid || !bill.isMade(today)) return emptyList()
        val isNotified = plan.kind != AlertKind.IN_APP
        val firstDay = bill.closingDay + 1
        return buildList {
            if (plan.newBill != NewBill.NOTHING) add(Mention(firstDay, isNotified && plan.newBill == NewBill.NOTIFY))
            bill.dueDay?.let { due ->
                plan.daysBefore.forEach { add(Mention(maxOf(due - it, firstDay), isNotified)) }
                add(Mention(due + 1, isNotified))
                if (plan.untilPaid && today > due) add(Mention(today, isNotified))
            }
            putOffTo?.let { add(Mention(it, isNotified)) }
        }.filter { it.day <= today }
    }
}
