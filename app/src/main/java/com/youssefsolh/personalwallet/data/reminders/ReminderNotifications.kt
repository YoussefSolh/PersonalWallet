package com.youssefsolh.personalwallet.data.reminders

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.presentation.amounts.withSpokenAmounts
import com.youssefsolh.personalwallet.presentation.alerts.cardDueText
import com.youssefsolh.personalwallet.presentation.alerts.cardHints
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.circles.titleOf
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.shortfall.shortfallLines
import com.youssefsolh.personalwallet.presentation.shortfall.shortfallTitle
import com.youssefsolh.personalwallet.presentation.subscriptions.trialText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.math.BigDecimal
import java.util.Locale

/**
 * Writes the notifications.
 *
 * While app lock is on, only the functions that start with "locked" are used. They get no names and
 * no amounts, so none can end up anywhere in a notification, and their buttons open the app
 * instead of doing something themselves.
 */
class ReminderNotifications(
    private val context: Context,
    /** Whether the names of savings goals come without their emoji. It has to be said for what names one. */
    private val drawnIcons: Boolean = true
) {

    // Outside an activity the language chosen in the app has to be asked for
    private val localized = ContextCompat.getContextForLanguage(context)
    private val locale: Locale = localized.resources.configuration.locales[0]

    fun bill(reminder: Reminder.Bill, name: UiText, amount: String): NotificationCompat.Builder {
        val ruleId = reminder.rule.id
        return builder(ReminderKind.BILLS, name.asString(localized, drawnIcons), "${due(reminder.date, reminder.daysLeft)} · $amount", hidden = R.string.notify_locked_bill)
            .about(listOf(ruleId))
            .setContentIntent(open(OutsideScreen.BILL, ruleId))
            // Books something, so only the owner of the phone may do it. Before Android 12 a button can't ask for the phone to
            // be unlocked, and the bill opens in the app instead
            .addAction(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    unlocked(R.string.bill_add, ReminderActionReceiver.pendingIntent(context, ReminderAction.ADD, ruleId, reminder.index))
                } else {
                    NotificationCompat.Action.Builder(0, text(R.string.bill_add), open(OutsideScreen.BILL, ruleId)).build()
                }
            )
            .addAction(unlocked(R.string.notify_later, ReminderActionReceiver.pendingIntent(context, ReminderAction.LATER, ruleId, reminder.index)))
    }

    /** Takes the place of a bill's notification when "Add" did not work, with [wasLocked] because the phone was not unlocked. */
    fun billFailed(ruleId: String, name: UiText, wasLocked: Boolean): NotificationCompat.Builder =
        builder(
            ReminderKind.BILLS,
            localized.getString(R.string.notify_add_failed, name.asString(localized, drawnIcons)),
            text(if (wasLocked) R.string.notify_add_locked_text else R.string.notify_add_failed_text),
            hidden = R.string.notify_locked_bill
        ).about(listOf(ruleId)).setContentIntent(open(OutsideScreen.BILL, ruleId))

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

    /** It goes with the bills. Nothing is written down from it: the form asks for the wallet and the amount. */
    fun circle(reminder: Reminder.Circle, amount: String): NotificationCompat.Builder {
        val id = reminder.book.circle.id
        val title = titleOf(reminder.book, reminder.news, amount).asString(localized, drawnIcons)
        return builder(ReminderKind.BILLS, title, due(reminder.date, reminder.daysLeft), hidden = R.string.notify_locked_circle)
            .about(listOf(reminder.news.idIn(id)))
            .setContentIntent(open(OutsideScreen.CIRCLE, id))
    }

    /** [newsIds] are those of CircleNews.idIn. */
    fun lockedCircles(newsIds: List<String>): NotificationCompat.Builder {
        val single = newsIds.map { it.substringBefore('/') }.distinct().singleOrNull()
        return locked(ReminderKind.BILLS, R.string.notify_locked_circle)
            .about(newsIds)
            .setContentIntent(if (single != null) open(OutsideScreen.CIRCLE, single) else open(OutsideScreen.CIRCLES))
    }

    fun card(reminder: Reminder.CardBill, amount: String): NotificationCompat.Builder {
        val due = cardDueText(reminder, locale).asString(localized, drawnIcons)
        return builder(cardGroup(reminder), cardTitle(reminder, amount), due, hidden = R.string.notify_locked_card)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(speakable((listOf(due) + cardHints(reminder).map(::text)).joinToString("\n")))
            )
            .about(listOf(PayCardRoute.idOf(reminder)))
            .setContentIntent(open(OutsideScreen.WALLET, reminder.card.id))
            .addAction(0, text(R.string.alerts_already_paid), open(OutsideScreen.PAY_CARD, PayCardRoute.idOf(reminder)))
            .addAction(unlocked(R.string.alerts_tomorrow, ReminderActionReceiver.tomorrowIntent(context, reminder.card.id, reminder.closingDay)))
    }

    /** A button that works from Android 12 on only after the phone was unlocked. Before that it works right away. */
    private fun unlocked(@StringRes name: Int, intent: PendingIntent): NotificationCompat.Action =
        NotificationCompat.Action.Builder(0, text(name), intent).setAuthenticationRequired(true).build()

    /** Holds the bills of several cards together, and makes the one sound for all of them. [titles] are those of the bills. */
    fun cardSummary(titles: List<String>, group: ReminderKind): NotificationCompat.Builder =
        builder(
            group,
            plural(R.plurals.notify_cards_more, titles.size),
            titles.joinToString(text(R.string.list_separator)),
            hidden = R.string.notify_locked_card
        )
            .setStyle(NotificationCompat.InboxStyle().also { style -> titles.take(MAX_LINES).forEach { style.addLine(speakable(it)) } })
            .setGroupSummary(true)
            .setContentIntent(open(OutsideScreen.ALERTS))

    fun cardTitle(reminder: Reminder.CardBill, amount: String): String =
        localized.getString(R.string.notify_card_bill, reminder.card.name, amount)

    fun cardGroup(reminder: Reminder.CardBill): ReminderKind = ReminderKind.forCard(reminder.kind) ?: ReminderKind.CARDS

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
            .about(listOf(account.id))
            .setContentIntent(open(OutsideScreen.WALLET, account.id))
    }

    fun lockedLowBalance(accountIds: List<String>): NotificationCompat.Builder =
        locked(ReminderKind.LOW_BALANCE, R.string.notify_locked_low_balance).about(accountIds).setContentIntent(open(OutsideScreen.ALERTS))

    /** Amounts are written with [money]. */
    fun runsShort(shortfall: Shortfall, money: (BigDecimal, MoneyUnit) -> String): NotificationCompat.Builder {
        val lines = shortfallLines(shortfall, locale) { amount, unit -> UiText.Plain(money(amount, unit)) }.map { it.asString(localized, drawnIcons) }
        return builder(ReminderKind.RUNS_SHORT, shortfallTitle(shortfall).asString(localized, drawnIcons), lines.first(), hidden = R.string.notify_locked_short)
            .setStyle(NotificationCompat.BigTextStyle().bigText(speakable(lines.joinToString("\n"))))
            .about(listOf(shortfall.subject.id))
            .setContentIntent(open(OutsideScreen.RUNS_SHORT))
    }

    /** [ids] are those of what runs short, see Shortfall. */
    fun lockedRunsShort(ids: List<String>): NotificationCompat.Builder =
        locked(ReminderKind.RUNS_SHORT, R.string.notify_locked_short).about(ids).setContentIntent(open(OutsideScreen.RUNS_SHORT))

    /** The free trial of a subscription ends, and then it costs [price]. */
    fun trial(rule: RecurringTransaction, name: UiText, price: String): NotificationCompat.Builder {
        val text = trialText(rule.trialEndsOn ?: 0, UiText.Plain(price), locale).asString(localized, drawnIcons)
        return builder(ReminderKind.BILLS, uiText(R.string.subs_trial_ends, name).asString(localized, drawnIcons), text, hidden = R.string.notify_locked_trial)
            .setStyle(NotificationCompat.BigTextStyle().bigText(speakable(text)))
            .about(listOf(rule.id))
            .setContentIntent(open(OutsideScreen.SUBSCRIPTIONS))
    }

    fun lockedTrials(ruleIds: List<String>): NotificationCompat.Builder =
        locked(ReminderKind.BILLS, R.string.notify_locked_trial).about(ruleIds).setContentIntent(open(OutsideScreen.SUBSCRIPTIONS))

    /** [entries] are the names and amounts of what was added by itself. */
    fun added(entries: List<Pair<UiText, String>>): NotificationCompat.Builder {
        val lines = entries.map { (name, amount) -> "${name.asString(localized, drawnIcons)} · $amount" }
        val single = entries.singleOrNull()
        val title = if (single != null) {
            localized.getString(R.string.notify_added_one, single.first.asString(localized, drawnIcons))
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
    fun lockedBills(ruleIds: List<String>): NotificationCompat.Builder {
        // With one bill the app can go straight to it
        val ruleId = ruleIds.singleOrNull()
        val add = if (ruleId != null) open(OutsideScreen.BILL, ruleId) else open(OutsideScreen.RECURRING)
        val later = open(OutsideScreen.BILLS_LATER)
        return locked(ReminderKind.BILLS, R.string.notify_locked_bill)
            .about(ruleIds)
            .setContentIntent(add)
            .addAction(0, text(R.string.bill_add), add)
            .addAction(0, text(R.string.notify_later), later)
    }

    fun lockedDebts(): NotificationCompat.Builder =
        locked(ReminderKind.DEBTS, R.string.notify_locked_debt).setContentIntent(open(OutsideScreen.DEBTS))

    /** [bills] are ids as PayCardRoute writes them. */
    fun lockedCards(bills: List<String>, group: ReminderKind): NotificationCompat.Builder {
        val single = bills.singleOrNull()
        return locked(group, R.string.notify_locked_card)
            .about(bills)
            .setContentIntent(if (single != null) open(OutsideScreen.WALLET, PayCardRoute.fromId(single).cardId) else open(OutsideScreen.ALERTS))
            .apply { if (single != null) addAction(0, text(R.string.alerts_already_paid), open(OutsideScreen.PAY_CARD, single)) }
            .addAction(0, text(R.string.alerts_tomorrow), open(OutsideScreen.CARDS_LATER))
    }

    /** Notes which bills or accounts it is about, for the time when one of them is dealt with. Ids name nothing. */
    private fun NotificationCompat.Builder.about(ids: List<String>) = addExtras(bundleOf(ABOUT to ids.toTypedArray()))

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

    private fun due(date: Long, daysLeft: Int): String = dueText(date, daysLeft, locale).asString(localized, drawnIcons)

    private fun text(@StringRes id: Int): String = localized.getString(id)

    private fun speakable(text: String): CharSequence = text.withSpokenAmounts(text(R.string.amount_hidden))

    private fun plural(@PluralsRes id: Int, count: Int): String =
        localized.resources.getQuantityString(id, count, count)

    private fun open(screen: OutsideScreen, id: String? = null): PendingIntent =
        OpenScreenActivity.pendingIntent(context, screen, id)

    companion object {
        private const val ABOUT = "about"

        /** An inbox style shows no more. */
        private const val MAX_LINES = 5

        /** What [about] has noted. Empty for a notification that notes nothing. */
        fun idsIn(notification: Notification): List<String> = notification.extras.getStringArray(ABOUT)?.toList().orEmpty()
    }
}
