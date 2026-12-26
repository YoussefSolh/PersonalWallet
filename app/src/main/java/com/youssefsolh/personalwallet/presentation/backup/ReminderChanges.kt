package com.youssefsolh.personalwallet.presentation.backup

import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isCard

/** What a restore has made of the reminders, as the names that the settings have for them. */
internal class ReminderChanges private constructor(
    /** What the phone would have reminded of until now, and does not any more. */
    val silenced: List<Int>,
    /** What is set differently now, or was switched on. */
    val changed: List<Int>
) {
    private class Kind(@StringRes val name: Int, val isOn: (ReminderSettings) -> Boolean, val how: (ReminderSettings) -> Any = {})

    companion object {
        private val kinds = listOf(
            Kind(R.string.reminders_bills, { it.bills }),
            Kind(R.string.reminders_debts, { it.debts }),
            Kind(R.string.reminders_cards, { it.card.reachesPhone }, how = { it.card }),
            Kind(R.string.reminders_before, { true }, how = { it.daysBefore }),
            Kind(R.string.reminders_time, { true }, how = { it.morningTime }),
            Kind(R.string.reminders_low_balance, { it.lowBalance }),
            Kind(R.string.short_title, { it.runsShort }),
            Kind(R.string.reminders_added, { it.added }),
            Kind(R.string.reminders_evening, { it.evening }, how = { it.eveningTime })
        )

        /** [wallets] are those that are there now. */
        fun between(before: ReminderSettings?, after: ReminderSettings?, wallets: List<Wallet>): ReminderChanges {
            if (before == null || after == null) return ReminderChanges(emptyList(), emptyList())
            val counted = kinds.filter { it.name != R.string.reminders_cards || wallets.followGeneralPlan }
            return ReminderChanges(
                silenced = counted.filter { it.isOn(before) && !it.isOn(after) }.map { it.name },
                changed = counted.filter { it.isOn(after) && (!it.isOn(before) || it.how(before) != it.how(after)) }.map { it.name }
            )
        }

        /** Without a card the plan is there for the first one. */
        private val List<Wallet>.followGeneralPlan: Boolean
            get() = filter { it.isCard }.let { cards -> cards.isEmpty() || cards.any { it.ownPlan == null } }
    }
}

private val Wallet.ownPlan: CardReminderPlan? get() = CardReminderPlan.from(cardReminders)

/** Whether the phone, and not only the app, tells of it. */
private val CardReminderPlan.reachesPhone: Boolean get() = isOn && kind != AlertKind.IN_APP

/** Whether there is anything for which the phone has to let notifications through. */
internal fun ReminderSettings.tellsAnything(wallets: List<Wallet>): Boolean =
    bills || debts || card.reachesPhone || lowBalance || runsShort || added || evening || wallets.any { it.isCard && it.ownPlan?.reachesPhone == true }
