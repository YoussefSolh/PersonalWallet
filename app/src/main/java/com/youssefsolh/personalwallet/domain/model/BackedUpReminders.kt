package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable

/**
 * The [ReminderSettings] as they are in a backup. What is missing there, or can't be, is null or left out, and then the
 * phone keeps its own setting.
 */
@Serializable
data class BackedUpReminders(
    val bills: Boolean? = null,
    val debts: Boolean? = null,
    /** See [CardReminderPlan.toText], as it is kept with a card that has a plan of its own. */
    val cardReminders: String? = null,
    val daysBefore: Int? = null,
    val added: Boolean? = null,
    val lowBalance: Boolean? = null,
    val evening: Boolean? = null,
    val morningTime: Int? = null,
    val eveningTime: Int? = null
) {
    fun over(settings: ReminderSettings) = ReminderSettings(
        bills = bills ?: settings.bills,
        debts = debts ?: settings.debts,
        card = CardReminderPlan.from(cardReminders) ?: settings.card,
        daysBefore = daysBefore?.takeIf { it in ReminderSettings.DAYS_BEFORE } ?: settings.daysBefore,
        added = added ?: settings.added,
        lowBalance = lowBalance ?: settings.lowBalance,
        evening = evening ?: settings.evening,
        morningTime = morningTime?.takeIf { it in ReminderSettings.MINUTES_OF_DAY } ?: settings.morningTime,
        eveningTime = eveningTime?.takeIf { it in ReminderSettings.MINUTES_OF_DAY } ?: settings.eveningTime
    )

    companion object {
        fun of(settings: ReminderSettings) = BackedUpReminders(
            bills = settings.bills,
            debts = settings.debts,
            cardReminders = settings.card.toText(),
            daysBefore = settings.daysBefore,
            added = settings.added,
            lowBalance = settings.lowBalance,
            evening = settings.evening,
            morningTime = settings.morningTime,
            eveningTime = settings.eveningTime
        )
    }
}
