package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.CircleNews
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.math.BigDecimal
import java.security.MessageDigest

/** What the user wants to be reminded of, and at what time of the day. */
data class ReminderSettings(
    /** Bills on the day they are due. */
    val bills: Boolean = true,
    /** Debts with people, on the due date and once more when it has passed. */
    val debts: Boolean = true,
    /** Bills of credit cards, as long as a card has no plan of its own. */
    val card: CardReminderPlan = CardReminderPlan(),
    /** Another reminder of a bill or a debt so many days before. 0 for none. */
    val daysBefore: Int = 0,
    /** Tells quietly what was added by itself while the app was closed. */
    val added: Boolean = true,
    /** Tells quietly, once, when there is less in an account than the user wants to have there. */
    val lowBalance: Boolean = true,
    /** Tells quietly, once, when planned payments will take an account too low. */
    val runsShort: Boolean = true,
    /** Asks in the evening of a day without any entry. */
    val evening: Boolean = false,
    /** Minutes since midnight, as the clock on the wall shows them. All reminders but the one of the evening come at this time. */
    val morningTime: Int = 9 * 60,
    val eveningTime: Int = 20 * 60
) {
    companion object {
        /** The choices for [daysBefore]. */
        val DAYS_BEFORE = listOf(0, 1, 3, 7)
        val MINUTES_OF_DAY = 0 until 24 * 60
    }
}

/** A bill, a debt, the bill of a credit card or a payment in a savings circle that has to be mentioned today. */
sealed interface Reminder {
    /** The day it is due. Null when nobody has said it. */
    val date: Long?

    /** 0 when it is due today, more when it is still to come, less when its day has passed. */
    val daysLeft: Int?

    /**
     * The same for the same bill or debt, also after a restore has given it another id. It is
     * kept for that day, sealed.
     */
    val content: String
        get() {
            val what = when (this) {
                is Bill -> listOf("bill", rule.description, rule.type, rule.nextAmount.plain(), rule.dateOf(index))
                is Debt -> listOf("debt", debt.debt.person, debt.debt.direction, debt.debt.currency, debt.remaining.plain(), date)
                is CardBill -> listOf("card", card.name, card.currency, closingDay, amount.plain())
                is Circle -> listOf("circle", book.circle.name, book.circle.currency, news.kind, news.day, news.amount.plain())
            }
            return MessageDigest.getInstance("SHA-256").digest(what.joinToString("\n").toByteArray()).joinToString("") { "%02x".format(it) }
        }

    private fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()

    /** Date number [index] of a bill that is not answered yet. */
    data class Bill(
        val rule: RecurringTransaction,
        val index: Int,
        override val date: Long,
        override val daysLeft: Int
    ) : Reminder

    data class Debt(val debt: PersonDebtWithPayments, override val date: Long, override val daysLeft: Int) : Reminder

    /** Something in a savings circle: the user has to pay in, has their turn, or others have not paid yet. */
    data class Circle(val book: CircleBook, val news: CircleNews, override val daysLeft: Int) : Reminder {
        override val date: Long get() = LocalDays.start(news.day)
    }

    /** The bill of a credit card that was made on [closingDay], with the [amount] that is open on it and on those before it. */
    data class CardBill(
        val card: Wallet,
        val amount: BigDecimal,
        val closingDay: Long,
        override val date: Long?,
        override val daysLeft: Int?,
        val kind: AlertKind = AlertKind.NORMAL,
        /** A part was paid as an answer to a reminder, and the [amount] is what is left. */
        val isRest: Boolean = false
    ) : Reminder {
        /** Tells this bill from every other one. */
        val key: String get() = keyOf(card.id, closingDay)

        companion object {
            fun keyOf(cardId: String, closingDay: Long) = "card/$cardId/$closingDay"
        }
    }
}
