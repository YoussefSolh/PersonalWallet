package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * The [ReminderSettings] as they are in a backup. What is missing there, or can't be, is null or left out, and then the
 * phone keeps its own setting. In a backup it is read with [LenientReminders].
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
    val runsShort: Boolean? = null,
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
        // A backup from before there was this warning says it with the low balance, as the phone does after an update
        runsShort = runsShort ?: lowBalance ?: settings.runsShort,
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
            runsShort = settings.runsShort,
            evening = settings.evening,
            morningTime = settings.morningTime,
            eveningTime = settings.eveningTime
        )
    }
}

/**
 * The money of a backup is right whatever stands in its reminders, so a setting that can't be read is left out instead of
 * the whole backup.
 */
object LenientReminders : JsonTransformingSerializer<BackedUpReminders>(BackedUpReminders.serializer()) {

    override fun transformDeserialize(element: JsonElement): JsonElement {
        val known = BackedUpReminders.serializer().descriptor
        return JsonObject(
            (element as? JsonObject).orEmpty().filter { (name, value) ->
                val index = known.getElementIndex(name)
                index != CompositeDecoder.UNKNOWN_NAME && value is JsonPrimitive && value.fits(known.getElementDescriptor(index).kind)
            }
        )
    }

    private fun JsonPrimitive.fits(kind: SerialKind): Boolean = when (kind) {
        PrimitiveKind.STRING -> isString
        PrimitiveKind.BOOLEAN -> !isString && booleanOrNull != null
        else -> !isString && intOrNull != null
    }
}
