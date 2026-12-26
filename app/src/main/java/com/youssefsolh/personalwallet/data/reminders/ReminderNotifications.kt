package com.youssefsolh.personalwallet.data.reminders

import android.app.PendingIntent
import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.amounts.withSpokenAmounts
import com.youssefsolh.personalwallet.presentation.alerts.cardDueText
import com.youssefsolh.personalwallet.presentation.alerts.cardHints
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import java.util.Locale

/**
 * Writes the notifications.
 *
 * While app lock is on, only the functions that start with "locked" are used. They get no names and
 * no amounts, so none can end up anywhere in a notification, and their buttons open the app
 * instead of doing something themselves.
 */
class ReminderNotifications(private val context: Context) {

    // Outside an activity the language chosen in the app has to be asked for
    private val localized = ContextCompat.getContextForLanguage(context)
    private val locale: Locale = localized.resources.configuration.locales[0]

    fun bill(reminder: Reminder.Bill, name: UiText, amount: String): NotificationCompat.Builder {
        val ruleId = reminder.rule.id
        return builder(ReminderKind.BILLS, name.asString(localized), "${due(reminder.date, reminder.daysLeft)} · $amount", hidden = R.string.notify_locked_bill)
            .setContentIntent(open(OutsideScreen.BILL, ruleId))
            .addAction(
                NotificationCompat.Action.Builder(
                    0, text(R.string.bill_add), ReminderActionReceiver.pendingIntent(context, ReminderAction.ADD, ruleId, reminder.index)
                )
                    // Nobody else who holds the locked phone can add something
                    .setAuthenticationRequired(true)
                    .build()
            )
            .addAction(
                0, text(R.string.notify_later), ReminderActionReceiver.pendingIntent(context, ReminderAction.LATER, ruleId, reminder.index)
            )
    }

    /** Takes the place of a bill's notification when "Add" did not work. */
    fun billFailed(ruleId: String, name: UiText): NotificationCompat.Builder =
        builder(
            ReminderKind.BILLS,
            localized.getString(R.string.notify_add_failed, name.asString(localized)),
            text(R.string.notify_add_failed_text),
            hidden = R.string.notify_locked_bill
        ).setContentIntent(open(OutsideScreen.BILL, ruleId))

    fun debt(reminder: Reminder.Debt, amount: String): NotificationCompat.Builder {
        val debt = reminder.debt.debt
        val title = localized.getString(
            if (debt.direction == DebtDirection.LENT) R.string.notify_debt_lent else R.string.notify_debt_borrowed,
            debt.person,
            amount
        )
        return builder(ReminderKind.DEBTS, title, due(reminder.date, reminder.daysLeft), hidden = R.string.notify_locked_debt)
            .setContentIntent(open(OutsideScreen.DEBT, debt.id))
    }

    fun card(reminder: Reminder.CardBill, amount: String): NotificationCompat.Builder {
        val due = cardDueText(reminder, locale).asString(localized)
        return builder(cardGroup(reminder), cardTitle(reminder, amount), due, hidden = R.string.notify_locked_card)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(speakable((listOf(due) + cardHints(reminder).map(::text)).joinToString("\n")))
            )
            .setContentIntent(open(OutsideScreen.WALLET, reminder.card.id))
            .addAction(0, text(R.string.alerts_already_paid), open(OutsideScreen.PAY_CARD, PayCardRoute.idOf(reminder)))
            .addAction(
                NotificationCompat.Action.Builder(
                    0, text(R.string.alerts_tomorrow), ReminderActionReceiver.tomorrowIntent(context, reminder.card.id, reminder.closingDay)
                )
                    .setAuthenticationRequired(true)
                    .build()
            )
    }

    /** Holds the bills of several cards together, and makes the one sound for all of them. The first is the loudest. */
    fun cardSummary(reminders: List<Pair<Reminder.CardBill, String>>): NotificationCompat.Builder {
        val lines = reminders.map { (reminder, amount) -> cardTitle(reminder, amount) }
        return builder(
            cardGroup(reminders.first().first),
            plural(R.plurals.notify_cards_more, reminders.size),
            lines.joinToString(text(R.string.list_separator)),
            hidden = R.string.notify_locked_card
        )
            .setStyle(NotificationCompat.InboxStyle().also { style -> lines.take(MAX_LINES).forEach { style.addLine(speakable(it)) } })
            .setGroupSummary(true)
            .setContentIntent(open(OutsideScreen.ALERTS))
    }

    private fun cardTitle(reminder: Reminder.CardBill, amount: String): String =
        localized.getString(R.string.notify_card_bill, reminder.card.name, amount)

    private fun cardGroup(reminder: Reminder.CardBill): ReminderKind = ReminderKind.forCard(reminder.kind) ?: ReminderKind.CARDS

    /** Shows what a reminder will be like. It names nothing, so app lock makes no difference. */
    fun test(kind: ReminderKind): NotificationCompat.Builder =
        builder(kind, text(R.string.notify_test), text(R.string.notify_test_text), hidden = null)
            .setContentIntent(open(OutsideScreen.ALERTS))

    /** [balance] and [limit] are written as amounts. */
    fun lowBalance(account: Wallet, balance: String, limit: String): NotificationCompat.Builder {
        val lines = listOf(
            localized.getString(R.string.wallet_balance_value, balance), localized.getString(R.string.low_balance_note, limit)
        )
        return builder(ReminderKind.LOW_BALANCE, account.name, lines.first(), hidden = R.string.notify_locked_low_balance)
            .setStyle(NotificationCompat.BigTextStyle().bigText(speakable(lines.joinToString("\n"))))
            .setContentIntent(open(OutsideScreen.WALLET, account.id))
    }

    fun lockedLowBalance(): NotificationCompat.Builder =
        locked(ReminderKind.LOW_BALANCE, R.string.notify_locked_low_balance).setContentIntent(open(OutsideScreen.ALERTS))

    /** [entries] are the names and amounts of what was added by itself. */
    fun added(entries: List<Pair<UiText, String>>): NotificationCompat.Builder {
        val lines = entries.map { (name, amount) -> "${name.asString(localized)} · $amount" }
        val single = entries.singleOrNull()
        val title = if (single != null) {
            localized.getString(R.string.notify_added_one, single.first.asString(localized))
        } else {
            plural(R.plurals.notify_added_more, entries.size)
        }
        return builder(ReminderKind.ADDED, title, single?.second ?: lines.first(), hidden = R.string.notify_locked_added)
            .setContentIntent(open(OutsideScreen.TRANSACTIONS))
            .apply {
                if (single == null) {
                    setStyle(NotificationCompat.InboxStyle().also { style -> lines.take(MAX_LINES).forEach { style.addLine(speakable(it)) } })
                }
            }
    }

    fun evening(): NotificationCompat.Builder =
        builder(ReminderKind.EVENING, text(R.string.notify_evening), text(R.string.notify_evening_text), hidden = null)
            .setContentIntent(open(OutsideScreen.ADD_EXPENSE))

    /** One for all bills: they could not be told apart. */
    fun lockedBills(reminders: List<Reminder.Bill>): NotificationCompat.Builder {
        // With one bill the app can go straight to it
        val ruleId = reminders.singleOrNull()?.rule?.id
        val add = if (ruleId != null) open(OutsideScreen.BILL, ruleId) else open(OutsideScreen.RECURRING)
        val later = open(OutsideScreen.BILLS_LATER)
        return locked(ReminderKind.BILLS, R.string.notify_locked_bill)
            .setContentIntent(add)
            .addAction(0, text(R.string.bill_add), add)
            .addAction(0, text(R.string.notify_later), later)
    }

    fun lockedDebts(): NotificationCompat.Builder =
        locked(ReminderKind.DEBTS, R.string.notify_locked_debt).setContentIntent(open(OutsideScreen.DEBTS))

    /** The first one is the loudest. */
    fun lockedCards(reminders: List<Reminder.CardBill>): NotificationCompat.Builder {
        val single = reminders.singleOrNull()
        return locked(cardGroup(reminders.first()), R.string.notify_locked_card)
            .setContentIntent(if (single != null) open(OutsideScreen.WALLET, single.card.id) else open(OutsideScreen.ALERTS))
            .apply { if (single != null) addAction(0, text(R.string.alerts_already_paid), open(OutsideScreen.PAY_CARD, PayCardRoute.idOf(single))) }
            .addAction(0, text(R.string.alerts_tomorrow), open(OutsideScreen.CARDS_LATER))
    }

    fun lockedAdded(): NotificationCompat.Builder =
        locked(ReminderKind.ADDED, R.string.notify_locked_added).setContentIntent(open(OutsideScreen.TRANSACTIONS))

    private fun locked(kind: ReminderKind, @StringRes title: Int) =
        builder(kind, text(title), text(R.string.notify_locked_text), hidden = null)

    /**
     * [hidden] is the title that the phone's lock screen shows when its owner hides sensitive
     * content there. Null when the notification says nothing that could be hidden.
     */
    private fun builder(kind: ReminderKind, title: String, text: String, @StringRes hidden: Int?): NotificationCompat.Builder =
        NotificationCompat.Builder(context, kind.channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand))
            .setContentTitle(speakable(title))
            .setContentText(speakable(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(kind.priority)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .apply {
                if (hidden == null) {
                    setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                } else {
                    setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    setPublicVersion(locked(kind, hidden).build())
                }
            }

    private fun due(date: Long, daysLeft: Int): String = dueText(date, daysLeft, locale).asString(localized)

    private fun text(@StringRes id: Int): String = localized.getString(id)

    private fun speakable(text: String): CharSequence = text.withSpokenAmounts(text(R.string.amount_hidden))

    private fun plural(@PluralsRes id: Int, count: Int): String =
        localized.resources.getQuantityString(id, count, count)

    private fun open(screen: OutsideScreen, id: String? = null): PendingIntent =
        OpenScreenActivity.pendingIntent(context, screen, id)

    private companion object {
        /** An inbox style shows no more. */
        const val MAX_LINES = 5
    }
}
