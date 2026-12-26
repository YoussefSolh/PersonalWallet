package com.youssefsolh.personalwallet.data.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.LookSettings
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
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.planning.entryName
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.filterNotNull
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
    private val lookSettings: LookSettings,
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

    private suspend fun hasDrawnIcons(): Boolean = lookSettings.look.filterNotNull().first().drawnIcons

    /** Those that are [silent] have made their sound already. */
    suspend fun show(reminders: List<Reminder>, silent: Set<Reminder> = emptySet()) {
        if (reminders.isEmpty() || !isAllowed()) return
        val bills = reminders.filterIsInstance<Reminder.Bill>()
        val debts = reminders.filterIsInstance<Reminder.Debt>()
        val circles = reminders.filterIsInstance<Reminder.Circle>()
        val cards = cardsToShow(reminders.filterIsInstance<Reminder.CardBill>())
        val notifications = ReminderNotifications(context, hasDrawnIcons())
        if (isLocked()) {
            if (cards.isNotEmpty()) {
                val group = notifications.cardGroup(cards.first())
                renewShared(ALL_CARDS, cards.map { PayCardRoute.idOf(it) }) { notifications.lockedCards(it, group).setSilent(silent.containsAll(cards)) }
            }
            if (bills.isNotEmpty()) renewShared(ALL_BILLS, bills.map { it.rule.id }) { notifications.lockedBills(it).setSilent(silent.containsAll(bills)) }
            if (debts.isNotEmpty()) renew(ALL_DEBTS, notifications.lockedDebts().setSilent(silent.containsAll(debts)))
            if (circles.isNotEmpty()) {
                renewShared(ALL_CIRCLES, circles.map { it.news.idIn(it.book.circle.id) }) { notifications.lockedCircles(it).setSilent(silent.containsAll(circles)) }
            }
            return
        }
        val names = loadNames()
        val currencies = currencyRepository.get().getAllCurrencies().first().associateBy { it.code }
        val blocked = blockedKinds()
        // Several at once make one sound. One that is silenced makes none, and does not take it from the others
        showCards(cards.map { it to names.money(it.amount, it.card.unit) }, notifications, silent)
        var isFirst = cards.none { it.kind != AlertKind.QUIET && it !in silent }
        for (bill in bills) {
            renew(billTag(bill.rule.id), notifications.bill(bill, names.of(bill.rule), names.amountOf(bill.rule)).setSilent(!isFirst || bill in silent))
            if (ReminderKind.BILLS !in blocked && bill !in silent) isFirst = false
        }
        // From the time when app lock was on
        bills.forEach { dropFromShared(ALL_BILLS) { id -> id == it.rule.id } }
        for (circle in circles) {
            val amount = names.money(circle.news.amount, currencies.unitOf(circle.book.circle.currency))
            val id = circle.news.idIn(circle.book.circle.id)
            // Another round takes the place of the one before it, and of what was said while app lock was on
            fun isSame(other: String) = other.substringBeforeLast('/') == id.substringBeforeLast('/')
            removeCircles(::isSame)
            renew(CIRCLE + id.substringBeforeLast('/'), notifications.circle(circle, amount).setSilent(!isFirst || circle in silent))
            if (ReminderKind.BILLS !in blocked && circle !in silent) isFirst = false
        }
        for (debt in debts) {
            val amount = names.money(debt.debt.remaining, currencies.unitOf(debt.debt.debt.currency))
            renew(DEBT + debt.debt.debt.id, notifications.debt(debt, amount).setSilent(!isFirst || debt in silent))
            if (ReminderKind.DEBTS !in blocked && debt !in silent) isFirst = false
        }
    }

    /** The loudest first, without those that are told of only in the app. */
    private fun cardsToShow(cards: List<Reminder.CardBill>): List<Reminder.CardBill> {
        val blocked = blockedKinds()
        // Silenced in the phone's settings, they are not to be heard in another way
        if (ReminderKind.CARDS in blocked) return emptyList()
        return cards.filter { bill -> ReminderKind.forCard(bill.kind).let { it != null && it !in blocked } }.sortedByDescending { it.kind }
    }

    private fun showCards(cards: List<Pair<Reminder.CardBill, String>>, notifications: ReminderNotifications, silent: Set<Reminder>) {
        if (cards.isEmpty()) return
        dropFromShared(ALL_CARDS) { id -> cards.any { (bill, _) -> bill.card.id == PayCardRoute.fromId(id).cardId } }
        // Those that are still there from yesterday stay in the group. Taking away what holds it together would take them away
        val own = cards.map { (bill, _) -> CARD + bill.card.id }
        val others = groupedCards().filter { it.tag !in own }
        val isGroup = cards.size > 1 || others.isNotEmpty()
        for ((bill, amount) in cards) {
            renew(
                CARD + bill.card.id,
                notifications.card(bill, amount).setSilent(bill in silent).apply {
                    if (isGroup) setGroup(CARD_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                }
            )
        }
        if (isGroup) {
            val titles = cards.map { (bill, amount) -> notifications.cardTitle(bill, amount) } + others.map { it.title }
            postSummary(titles, notifications.cardGroup(cards.first().first), isNews = cards.any { (bill, _) -> bill !in silent }, notifications)
        } else {
            manager.cancel(CARD_SUMMARY, ID)
        }
    }

    /** It makes a sound each time there is something new in the group. */
    private fun postSummary(titles: List<String>, group: ReminderKind, isNews: Boolean, notifications: ReminderNotifications) = post(
        CARD_SUMMARY,
        notifications.cardSummary(titles, group)
            .setGroup(CARD_GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(!isNews)
            .setSilent(!isNews)
    )

    private fun groupedCards(): List<StatusBarNotification> =
        manager.activeNotifications.filter { it.tag?.startsWith(CARD) == true && it.notification.group == CARD_GROUP }

    private val StatusBarNotification.title: String get() = notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString()

    /**
     * Shows the one that speaks of several things without naming them. What it spoke of before and was not dealt with
     * belongs to it still.
     */
    private fun renewShared(
        tag: String,
        new: List<String>,
        // Another bill of the same card takes the place of the older one
        isSame: (id: String) -> String = { it.substringBeforeLast('/') },
        build: (ids: List<String>) -> NotificationCompat.Builder
    ) {
        val ids = (new + shared(tag)?.let { ReminderNotifications.idsIn(it.notification) }.orEmpty()).distinctBy(isSame)
        renew(tag, build(ids))
    }

    private fun shared(tag: String): StatusBarNotification? = manager.activeNotifications.firstOrNull { it.tag == tag }

    /** Some of what a shared notification speaks of is over. It stays for the rest, without another sound. */
    private fun dropFromShared(tag: String, isOver: (id: String) -> Boolean) {
        val shown = shared(tag)?.notification ?: return
        val ids = ReminderNotifications.idsIn(shown)
        val rest = ids.filterNot(isOver)
        val notifications = ReminderNotifications(context)
        when {
            rest.size == ids.size -> Unit
            rest.isEmpty() -> manager.cancel(tag, ID)
            tag == ALL_CARDS -> post(tag, notifications.lockedCards(rest, groupOf(shown)))
            tag == ALL_BILLS -> post(tag, notifications.lockedBills(rest))
            tag == ALL_LOW -> post(tag, notifications.lockedLowBalance(rest))
            tag == ALL_SHORT -> post(tag, notifications.lockedRunsShort(rest))
            tag == ALL_TRIALS -> post(tag, notifications.lockedTrials(rest))
            tag == ALL_CIRCLES -> post(tag, notifications.lockedCircles(rest))
        }
    }

    /** The one it was shown in. Android 7 has none. */
    private fun groupOf(notification: Notification): ReminderKind =
        ReminderKind.entries.firstOrNull { it.channel == NotificationCompat.getChannelId(notification) } ?: ReminderKind.CARDS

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
            renewShared(ALL_LOW, accounts.map { it.id }) { notifications.lockedLowBalance(it) }
            return true
        }
        val names = loadNames()
        for (account in accounts) {
            val limit = account.lowBalance ?: continue
            renew(LOW + account.id, notifications.lowBalance(account, names.money(account.balance, account.unit), names.money(limit, account.unit)))
        }
        return true
    }

    /** Tells where money will run short. False when the phone does not let it through. */
    suspend fun showRunsShort(shortfalls: List<Shortfall>): Boolean {
        if (!isAllowed() || ReminderKind.RUNS_SHORT in blockedKinds()) return false
        val notifications = ReminderNotifications(context, hasDrawnIcons())
        if (isLocked()) {
            renewShared(ALL_SHORT, shortfalls.map { it.subject.id }, isSame = { it }) { notifications.lockedRunsShort(it) }
            return true
        }
        val names = loadNames()
        shortfalls.forEach { renew(SHORT + it.subject.id, notifications.runsShort(it, names::money)) }
        return true
    }

    /** Tells of free trials that end. False when the phone does not let it through. */
    suspend fun showTrials(rules: List<RecurringTransaction>): Boolean {
        if (!isAllowed() || ReminderKind.BILLS in blockedKinds()) return false
        val notifications = ReminderNotifications(context, hasDrawnIcons())
        if (isLocked()) {
            renewShared(ALL_TRIALS, rules.map { it.id }) { notifications.lockedTrials(it) }
            return true
        }
        val names = loadNames()
        rules.forEach { renew(TRIAL + it.id, notifications.trial(it, names.of(it), names.amountOf(it))) }
        return true
    }

    /** [entries] were added by themselves, each from its rule. */
    suspend fun showAdded(entries: List<Transaction>) {
        if (entries.isEmpty() || !isAllowed()) return
        val notifications = ReminderNotifications(context, hasDrawnIcons())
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

    /** After "Add" in a notification did not work, with [wasLocked] because the phone was not unlocked. */
    suspend fun showBillFailed(rule: RecurringTransaction, wasLocked: Boolean = false) {
        if (!isAllowed() || isLocked()) return
        post(billTag(rule.id), ReminderNotifications(context, hasDrawnIcons()).billFailed(rule.id, loadNames().of(rule), wasLocked))
    }

    fun removeBill(ruleId: String) {
        manager.cancel(billTag(ruleId), ID)
        dropFromShared(ALL_BILLS) { it == ruleId }
    }

    fun removeCard(cardId: String) = removeCards { it == cardId }

    /**
     * Takes away what is shown about cards, low balances, money that runs short, free trials and savings circles, but for these: the other
     * bills are paid by now, there is enough in the other accounts again, or all that was cleared in the app.
     */
    fun keepOnly(
        cardIds: Set<String>,
        lowAccountIds: Set<String>,
        shortIds: Set<String> = emptySet(),
        trialIds: Set<String> = emptySet(),
        circleNewsIds: Set<String> = emptySet()
    ) {
        removeCards { it !in cardIds }
        keepOnly(lowAccountIds, LOW, ALL_LOW)
        keepOnly(shortIds, SHORT, ALL_SHORT)
        keepOnly(trialIds, TRIAL, ALL_TRIALS)
        keepOnly(circleNewsIds, CIRCLE, ALL_CIRCLES)
    }

    /** Takes away what is shown about this savings circle, but for these, see CircleNews.idIn. */
    fun keepOfCircle(circleId: String, newsIds: Set<String>) = removeCircles { it.startsWith("$circleId/") && it !in newsIds }

    private fun removeCircles(isOver: (newsId: String) -> Boolean) {
        manager.activeNotifications.mapNotNull { it.tag }
            .filter { it.startsWith(CIRCLE) && isOver(it.removePrefix(CIRCLE)) }
            .forEach { manager.cancel(it, ID) }
        dropFromShared(ALL_CIRCLES, isOver)
    }

    private fun keepOnly(ids: Set<String>, prefix: String, shared: String) {
        manager.activeNotifications.mapNotNull { it.tag }
            .filter { it.startsWith(prefix) && it.removePrefix(prefix) !in ids }
            .forEach { manager.cancel(it, ID) }
        dropFromShared(shared) { it !in ids }
    }

    private fun removeCards(isOver: (cardId: String) -> Boolean) {
        val grouped = groupedCards()
        manager.activeNotifications.mapNotNull { it.tag }
            .filter { it.startsWith(CARD) && isOver(it.removePrefix(CARD)) }
            .forEach { manager.cancel(it, ID) }
        val rest = grouped.filterNot { isOver(it.tag.removePrefix(CARD)) }
        if (rest.isEmpty()) {
            manager.cancel(CARD_SUMMARY, ID)
        } else if (rest.size < grouped.size) {
            val group = shared(CARD_SUMMARY)?.let { groupOf(it.notification) } ?: ReminderKind.CARDS
            postSummary(rest.map { it.title }, group, isNews = false, ReminderNotifications(context))
        }
        dropFromShared(ALL_CARDS) { isOver(PayCardRoute.fromId(it).cardId) }
    }

    /**
     * Does what [coverNames] does when something is still shown that app lock would not let through, or an amount although
     * all are hidden.
     */
    suspend fun coverLeftovers() {
        val isLocked = isLocked()
        if (!isLocked && !hiddenAmounts.areHidden.first()) return
        // The others name nothing
        val naming = manager.activeNotifications.map { it.notification }.filter { it.visibility != NotificationCompat.VISIBILITY_PUBLIC }
        if (naming.any { isLocked || !it.hidesAmount }) coverNames()
    }

    private val Notification.hidesAmount: Boolean
        get() = listOf(NotificationCompat.EXTRA_TITLE, NotificationCompat.EXTRA_TEXT).any { HIDDEN_AMOUNT in extras.getCharSequence(it).toString() }

    /**
     * When app lock is switched on, or the user hides all amounts: what is shown was written before that. Ones that name
     * nothing take their place, without a sound, because nobody is told of a bill twice.
     */
    fun coverNames() {
        val shown = manager.activeNotifications.filter { it.tag != EVENING && it.tag != TEST }
        shown.forEach { manager.cancel(it.tag, it.id) }
        if (!isAllowed()) return
        val notifications = ReminderNotifications(context)
        fun about(prefix: String, shared: String) = shown.filter { it.tag.orEmpty().startsWith(prefix) || it.tag == shared }
        fun List<StatusBarNotification>.ids() = flatMap { ReminderNotifications.idsIn(it.notification) }.distinct()
        fun cover(tag: String, notification: NotificationCompat.Builder) = post(tag, notification.setSilent(true))

        val cards = about(CARD, ALL_CARDS)
        if (cards.ids().isNotEmpty()) cover(ALL_CARDS, notifications.lockedCards(cards.ids(), groupOf(cards.first().notification)))
        val bills = about(BILL, ALL_BILLS).ids()
        if (bills.isNotEmpty()) cover(ALL_BILLS, notifications.lockedBills(bills))
        if (about(DEBT, ALL_DEBTS).isNotEmpty()) cover(ALL_DEBTS, notifications.lockedDebts())
        val circles = about(CIRCLE, ALL_CIRCLES).ids()
        if (circles.isNotEmpty()) cover(ALL_CIRCLES, notifications.lockedCircles(circles))
        val low = about(LOW, ALL_LOW).ids()
        if (low.isNotEmpty()) cover(ALL_LOW, notifications.lockedLowBalance(low))
        val short = about(SHORT, ALL_SHORT).ids()
        if (short.isNotEmpty()) cover(ALL_SHORT, notifications.lockedRunsShort(short))
        val trials = about(TRIAL, ALL_TRIALS).ids()
        if (trials.isNotEmpty()) cover(ALL_TRIALS, notifications.lockedTrials(trials))
        if (shown.any { it.tag == ADDED }) cover(ADDED, notifications.lockedAdded())
    }

    /** When all data is deleted or replaced: nothing may be left that speaks of it, or that has a button for it. */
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
        const val SHORT = "short:"
        const val ALL_SHORT = "runs_short"
        const val TRIAL = "trial:"
        const val ALL_TRIALS = "trials"
        const val ALL_BILLS = "bills"
        const val ALL_DEBTS = "debts"
        const val ALL_CARDS = "cards"
        const val CIRCLE = "circle:"
        const val ALL_CIRCLES = "circles"
        const val ADDED = "added"
        const val EVENING = "evening"
        const val TEST = "test"
        const val CARD_GROUP = "cards"
        const val CARD_SUMMARY = "cards_summary"
        const val BILL = "bill:"
        fun billTag(ruleId: String) = BILL + ruleId
    }
}
