package com.youssefsolh.personalwallet.data.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.presentation.planning.entryName
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Shows notifications and takes them away again. Decides what they may say. */
@Singleton
class ReminderNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val hiddenAmounts: HiddenAmountsStore,
    // Lazy, because creating them opens the database, which is not wanted for taking notifications away
    private val walletRepository: Lazy<WalletRepository>,
    private val categoryRepository: Lazy<CategoryRepository>,
    private val currencyRepository: Lazy<CurrencyRepository>
) {
    private val manager get() = NotificationManagerCompat.from(context)

    /** Whether the phone lets the app show notifications at all. */
    fun isAllowed(): Boolean = manager.areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )

    /** The kinds that the user has switched off in the phone's settings. */
    fun blockedKinds(): Set<ReminderKind> {
        ReminderKind.createChannels(context)
        return ReminderKind.entries.filterTo(mutableSetOf()) { kind ->
            manager.getNotificationChannelCompat(kind.channel)?.importance == NotificationManagerCompat.IMPORTANCE_NONE
        }
    }

    private suspend fun isLocked(): Boolean = userPreferences.appLockEnabled.first()

    suspend fun show(reminders: List<Reminder>) {
        if (reminders.isEmpty() || !isAllowed()) return
        val bills = reminders.filterIsInstance<Reminder.Bill>()
        val debts = reminders.filterIsInstance<Reminder.Debt>()
        val cards = cardsToShow(reminders.filterIsInstance<Reminder.CardBill>())
        val notifications = ReminderNotifications(context)
        if (isLocked()) {
            if (bills.isNotEmpty()) renew(ALL_BILLS, notifications.lockedBills(bills))
            if (debts.isNotEmpty()) renew(ALL_DEBTS, notifications.lockedDebts())
            if (cards.isNotEmpty()) renew(ALL_CARDS, notifications.lockedCards(cards))
            return
        }
        val names = loadNames()
        val currencies = currencyRepository.get().getAllCurrencies().first().associateBy { it.code }
        // Several at once make one sound
        showCards(cards.map { it to names.money(it.amount, it.card.unit) }, notifications)
        var isFirst = cards.none { it.kind != AlertKind.QUIET }
        for (bill in bills) {
            renew(billTag(bill.rule.id), notifications.bill(bill, names.of(bill.rule), names.amountOf(bill.rule)).setSilent(!isFirst))
            isFirst = false
        }
        for (debt in debts) {
            val amount = names.money(debt.debt.remaining, currencies.unitOf(debt.debt.debt.currency))
            renew(DEBT + debt.debt.debt.id, notifications.debt(debt, amount).setSilent(!isFirst))
            isFirst = false
        }
    }

    /** The loudest first, without those that are told of only in the app. */
    private fun cardsToShow(cards: List<Reminder.CardBill>): List<Reminder.CardBill> =
        // Silenced in the phone's settings, they are not to be heard in another way
        if (ReminderKind.CARDS in blockedKinds()) {
            emptyList()
        } else {
            cards.filter { ReminderKind.forCard(it.kind) != null }.sortedByDescending { it.kind }
        }

    private fun showCards(cards: List<Pair<Reminder.CardBill, String>>, notifications: ReminderNotifications) {
        if (cards.isEmpty()) return
        // Together with it Android takes away all that belong to it, so it goes first
        manager.cancel(ALL_CARDS, ID)
        val isGroup = cards.size > 1
        for ((bill, amount) in cards) {
            renew(
                CARD + bill.card.id,
                notifications.card(bill, amount).apply {
                    if (isGroup) setGroup(CARD_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                }
            )
        }
        if (isGroup) {
            post(
                ALL_CARDS,
                notifications.cardSummary(cards).setGroup(CARD_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            )
        }
    }

    /** So that the user hears what a reminder of a card will be like. False when the phone does not let it through. */
    fun showTest(kind: AlertKind): Boolean {
        val group = ReminderKind.forCard(kind) ?: return false
        val blocked = blockedKinds()
        if (!isAllowed() || group in blocked || ReminderKind.CARDS in blocked) return false
        renew(TEST, ReminderNotifications(context).test(group))
        return true
    }

    /** Tells of [accounts] that have less in them than they should. False when the phone does not let it through. */
    suspend fun showLowBalances(accounts: List<Wallet>): Boolean {
        if (!isAllowed() || ReminderKind.LOW_BALANCE in blockedKinds()) return false
        val notifications = ReminderNotifications(context)
        if (isLocked()) {
            renew(ALL_LOW, notifications.lockedLowBalance())
            return true
        }
        val names = loadNames()
        for (account in accounts) {
            val limit = account.lowBalance ?: continue
            renew(LOW + account.id, notifications.lowBalance(account, names.money(account.balance, account.unit), names.money(limit, account.unit)))
        }
        return true
    }

    /** [entries] were added by themselves, each from its rule. */
    suspend fun showAdded(entries: List<Transaction>) {
        if (entries.isEmpty() || !isAllowed()) return
        val notifications = ReminderNotifications(context)
        if (isLocked()) {
            post(ADDED, notifications.lockedAdded())
            return
        }
        val names = loadNames()
        post(ADDED, notifications.added(entries.map { names.of(it) to names.amountOf(it) }))
    }

    fun showEvening() {
        if (isAllowed()) post(EVENING, ReminderNotifications(context).evening())
    }

    /** After "Add" in a notification did not work. */
    suspend fun showBillFailed(rule: RecurringTransaction) {
        if (!isAllowed() || isLocked()) return
        post(billTag(rule.id), ReminderNotifications(context).billFailed(rule.id, loadNames().of(rule)))
    }

    fun removeBill(ruleId: String) {
        manager.cancel(billTag(ruleId), ID)
        // The one for all bills can not say any more whether it is still true
        manager.cancel(ALL_BILLS, ID)
    }

    fun removeCard(cardId: String) = removeCards { it == cardId }

    /**
     * Takes away what is shown about cards and about low balances, but for these: the other bills are paid by now, there is
     * enough in the other accounts again, or both were cleared in the app.
     */
    fun keepOnly(cardIds: Set<String>, lowAccountIds: Set<String>) {
        removeCards { it !in cardIds }
        manager.activeNotifications.mapNotNull { it.tag }
            .filter { it.startsWith(LOW) && it.removePrefix(LOW) !in lowAccountIds || it == ALL_LOW && lowAccountIds.isEmpty() }
            .forEach { manager.cancel(it, ID) }
    }

    private fun removeCards(isOver: (cardId: String) -> Boolean) {
        val shown = manager.activeNotifications.mapNotNull { it.tag }.filter { it.startsWith(CARD) }
        val over = shown.filter { isOver(it.removePrefix(CARD)) }
        over.forEach { manager.cancel(it, ID) }
        // What speaks of all of them would be left alone, or can not say any more whether it is still true
        if (over.size == shown.size) manager.cancel(ALL_CARDS, ID)
    }

    /** When the user hides all amounts: what is shown already was written before. The app itself shows what is due as well. */
    fun removeAmounts() = manager.activeNotifications.filter { it.tag != EVENING && it.tag != TEST }.forEach { manager.cancel(it.tag, it.id) }

    /** When app lock is switched on, and when all data is deleted: nothing may be left that names something. */
    fun removeAll() = manager.cancelAll()

    /**
     * Shows it like a new one. A notification that is still there from yesterday would only change its text, without a
     * sound, because each makes one only once.
     */
    private fun renew(tag: String, notification: NotificationCompat.Builder) {
        manager.cancel(tag, ID)
        post(tag, notification)
    }

    // Whoever calls it has asked isAllowed
    @SuppressLint("MissingPermission")
    private fun post(tag: String, notification: NotificationCompat.Builder) {
        ReminderKind.createChannels(context)
        manager.notify(tag, ID, notification.build())
    }

    private suspend fun loadNames() = Names(
        wallets = walletRepository.get().getAllWallets().first().associateBy { it.id },
        categories = categoryRepository.get().getAllCategoriesIncludingDeleted().first().associateBy { it.id },
        locale = ContextCompat.getContextForLanguage(context).resources.configuration.locales[0],
        areAmountsHidden = hiddenAmounts.areHidden.first()
    )

    /** What bills and transactions are called, and their amounts in the currency of their wallet. */
    private class Names(
        private val wallets: Map<String, Wallet>,
        private val categories: Map<String, Category>,
        private val locale: Locale,
        private val areAmountsHidden: Boolean
    ) {
        fun of(rule: RecurringTransaction): UiText = ruleName(rule, categories[rule.categoryId], wallets[rule.toWalletId])

        fun of(entry: Transaction): UiText = entryName(entry, categories[entry.categoryId], wallets[entry.toWalletId])

        fun amountOf(rule: RecurringTransaction): String = money(rule.nextAmount, unitOf(rule.fromWalletId ?: rule.toWalletId))

        fun amountOf(entry: Transaction): String = money(entry.amount, unitOf(entry.fromWalletId ?: entry.toWalletId))

        private fun unitOf(walletId: String?): MoneyUnit = wallets[walletId]?.unit ?: MoneyUnit(symbol = "")

        fun money(amount: BigDecimal, unit: MoneyUnit): String = formatMoney(amount, unit, locale, areAmountsHidden)
    }

    private companion object {
        /** The tags tell the notifications apart. */
        const val ID = 1
        const val DEBT = "debt:"
        const val CARD = "card:"
        const val LOW = "low:"
        const val ALL_LOW = "low_balances"
        const val ALL_BILLS = "bills"
        const val ALL_DEBTS = "debts"
        const val ALL_CARDS = "cards"
        const val ADDED = "added"
        const val EVENING = "evening"
        const val TEST = "test"
        const val CARD_GROUP = "cards"
        fun billTag(ruleId: String) = "bill:$ruleId"
    }
}
