package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** How somebody wants to hear of something. */
enum class AlertKind {
    /** In the list of the app and nowhere else. */
    IN_APP,

    /** A notification without a sound. */
    QUIET,
    NORMAL,

    /** A notification that also comes up over what is on the screen. */
    URGENT
}

/** What happens when a new bill is there, long before it is due. */
enum class NewBill { NOTHING, IN_APP, NOTIFY }

/**
 * When and how the bills of credit cards are mentioned. There is one for all cards, and a card can have one of its
 * own. The time of the day is the same for every reminder, see [ReminderSettings.morningTime].
 */
@Serializable
data class CardReminderPlan(
    val isOn: Boolean = true,
    val newBill: NewBill = NewBill.IN_APP,
    /** Each of these many days before the due date, 0 for the day itself. */
    val daysBefore: Set<Int> = setOf(3, 0),
    /** From the due date on every day, and not only once more on the day after. */
    val untilPaid: Boolean = false,
    val kind: AlertKind = AlertKind.NORMAL
) {
    /** As it is kept with a card, in the database and in backups. */
    fun toText(): String = json.encodeToString(this)

    companion object {
        /** The choices for [daysBefore]. */
        val DAYS_BEFORE = listOf(14, 7, 3, 1, 0)

        // Everything is written down, so that a card keeps its plan when a later version has other defaults
        private val json = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        /** Null when there is none, or when nobody can read it: then what holds for all cards is better than nothing. */
        fun from(text: String?): CardReminderPlan? {
            if (text.isNullOrBlank()) return null
            val plan = runCatching { json.decodeFromString<CardReminderPlan>(text) }.getOrNull() ?: return null
            return plan.copy(daysBefore = plan.daysBefore.filterTo(mutableSetOf()) { it in DAYS_BEFORE })
        }

        /** What the earlier versions did, with their switch and their one number of days in advance. */
        fun asBefore(isOn: Boolean, daysBefore: Int) =
            CardReminderPlan(isOn = isOn, newBill = NewBill.NOTHING, daysBefore = setOf(0, daysBefore))
    }
}
