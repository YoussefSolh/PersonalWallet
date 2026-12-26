package com.youssefsolh.personalwallet.domain.shortfall

import com.youssefsolh.personalwallet.domain.left.PlannedMoney
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import com.youssefsolh.personalwallet.domain.usecase.BacklogRule
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.CardChange
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.withoutThoseOf
import java.math.BigDecimal
import java.util.Calendar
import java.util.SortedMap
import java.util.TimeZone

/** Everything a warning is worked out from, as it is at one moment. */
data class ShortfallSources(
    val now: Long,
    val wallets: List<Wallet>,
    val currencies: List<Currency>,
    val categories: List<Category> = emptyList(),
    val rules: List<RecurringTransaction> = emptyList(),
    val debts: List<PersonDebtWithPayments> = emptyList(),
    /** The transactions since [ShortfallCalculator.firstDay], and all that are written down for a day after today. */
    val entries: List<Transaction> = emptyList(),
    /** What was bought with each credit card and paid back, by the id of the card. Also what is written down for later. */
    val cards: Map<String, List<CardChange>> = emptyMap(),
    /** What other parts of the app have planned. */
    val items: List<PlannedItem> = emptyList(),
    val work: DailyWorkTimes = DailyWorkTimes()
)

/**
 * Finds the accounts in which there will be too little money within [DAYS_AHEAD] days, see [Shortfall].
 *
 * A warning that turns out wrong is worse than none, because the next one is not believed. So only plans count, and each
 * day is looked at when it is over: a salary and the rent on one day are no shortfall, in whatever order they come.
 *
 * What counts, and what does not:
 * - Every date of a recurring transaction, salaries and transfers included, and what is written down for a later day.
 * - Bills of credit cards on the day they are due, with what is planned to be bought until they are made, less the
 *   payments that are planned already. Without a due day nobody can say when money is missing.
 * - What the user has to pay back by a day. What others owe the user does not count, but it is named.
 * - What has waited for an answer counts for [WAITS] days, and of a bill only the last date that has passed: after that it
 *   was paid, most likely, and only not entered.
 * - No estimate of everyday spending. That is a guess.
 *
 * Which account pays a card or a debt is not known, so those count against all everyday money of their currency
 * together. When that is in a single account, it is that one. A currency without everyday money is
 * paid from that of the default currency, at the saved rate.
 */
class ShortfallCalculator(private val sources: ShortfallSources) {

    private val today = LocalDays.number(sources.now)
    private val lastDay = today + DAYS_AHEAD
    private val wallets = sources.wallets.associateBy { it.id }
    private val categories = sources.categories.associateBy { it.id }
    private val currencies = sources.currencies.associateBy { it.code }
    private val default = sources.currencies.firstOrNull { it.isDefault }

    /** The money for everyday spending, by its currency. Cash is a part of it. */
    private val everyday = sources.wallets
        .filter { it.kind == WalletKind.NORMAL && it.isEveryday && it.isInTotal }.groupBy { it.currency }

    private val rules = sources.rules.filter { rule ->
        listOfNotNull(rule.fromWalletId, rule.toWalletId).all { it in wallets } &&
            // The app pauses it instead of adding so much
            (rule.asksFirst || !BacklogRule.isTooLong(rule.startDate, rule.frequency, rule.nextIndex, sources.now, rule.endDate))
    }

    /** One plan on one day: what it changes in which wallet, or, in [open], in the everyday money of a currency. */
    private class Movement(
        val day: Long,
        val planned: PlannedMoney,
        val changes: Map<String, BigDecimal> = emptyMap(),
        val open: Pair<String, BigDecimal>? = null,
        val isConverted: Boolean = false,
        /** The savings goal it comes out of. It waits while there is too little in it. */
        val goalId: String? = null
    )

    /** Nothing can be said while the clock of the phone may be wrong, because then the app books nothing either. */
    fun outlook(): ShortfallOutlook {
        if (sources.work.isLongAgo(sources.now)) return ShortfallOutlook(isUnknown = true)
        val movements = (bookedToday.map(::ofEntry) + ofRules() + ofLater() + ofDebts() + ofCards() + ofItems()).filter { it.day <= lastDay }
        val happening = withoutWaitingForGoals(movements.sortedBy { it.day })
        val watched = watchedAccounts()
        val all = sources.wallets.filter { it.kind == WalletKind.NORMAL }.map { courseOf(Shortfall.Subject.Account(it), listOf(it), happening) }
        val (courses, others) = all.partition { it.wallets.single() in watched }
        val accounts = courses.mapNotNull { shortfallIn(it) }
        val joint = everyday.filter { it.value.size > 1 }.map { (currency, wallets) ->
            val unit = currencies[currency]?.unit ?: wallets.first().unit
            courseOf(Shortfall.Subject.Everyday(currency, unit, wallets), wallets, happening)
        }
        val together = joint.mapNotNull { course -> shortfallIn(course) { !it.isSaidBy(courses) } }
        val (blank, known) = (all + joint).filter { daysBelow(BigDecimal.ZERO, it).any() }.partition { it.isBlank }
        return ShortfallOutlook(
            shortfalls = (accounts + together).sortedWith(compareBy<Shortfall> { it.day }.thenBy { it.subject.id }),
            belowZero = sources.wallets.filter { it.kind == WalletKind.NORMAL && startOf(it).signum() < 0 },
            withoutBalance = blank.flatMap { it.wallets }.distinct(),
            notEnough = known.filter { it in others }.flatMap { it.wallets },
            notCounted = notCounted.distinctBy { it.source }
        )
    }

    /**
     * Whether what is missing altogether is missing in the accounts, on the same days: then it is no news. It can be the second time
     * for one of them, which is told of after the first, or an account can be below zero since before today.
     */
    private fun Shortfall.isSaidBy(accounts: List<Course>): Boolean {
        val same = accounts.filter { it.subject.currency == subject.currency }
        return (listOf(Shortfall.Missing(day, missing)) + listOfNotNull(worst)).all { (day, amount) ->
            same.fold(BigDecimal.ZERO) { sum, account -> sum + account.balanceOn(day).negate().max(BigDecimal.ZERO) } >= amount
        }
    }

    /**
     * Cash is filled up from an account without any plan, so it is only looked at when it is all there is. An account that
     * is not for everyday spending is looked at when the user wants to know when it is low.
     */
    private fun watchedAccounts(): List<Wallet> = sources.wallets.filter { wallet ->
        wallet.kind == WalletKind.NORMAL &&
            (wallet.lowBalance != null || wallet.isEveryday && (wallet.accountType != AccountType.CASH || everyday[wallet.currency] == listOf(wallet)))
    }

    // Day by day

    /** What becomes of the money in some wallets. */
    private class Course(
        val subject: Shortfall.Subject,
        val wallets: List<Wallet>,
        val start: BigDecimal,
        val changes: List<Pair<Movement, BigDecimal>>
    ) {
        /** What is there at the end of each day on which something happens. */
        val atEnd: SortedMap<Long, BigDecimal> = sortedMapOf<Long, BigDecimal>().also { atEnd ->
            var balance = start
            for ((movement, change) in changes) {
                balance += change
                atEnd[movement.day] = balance
            }
        }

        fun balanceOn(day: Long): BigDecimal = atEnd.headMap(day + 1).let { if (it.isEmpty()) start else it.getValue(it.lastKey()) }

        /** Nobody has said yet what is in them. */
        val isBlank: Boolean get() = start.signum() == 0 && wallets.all { it.openingBalance.signum() == 0 && it.balance.signum() <= 0 }
    }

    /** [movements] are in the order of their days. */
    private fun courseOf(subject: Shortfall.Subject, of: List<Wallet>, movements: List<Movement>): Course {
        val ids = of.mapTo(mutableSetOf()) { it.id }
        val hasAll = ids.containsAll(everyday[subject.currency].orEmpty().map { it.id })
        val changes = movements.mapNotNull { movement ->
            val open = movement.open?.takeIf { (currency, _) -> hasAll && currency == subject.currency }
            val change = movement.changes.filterKeys { it in ids }.values.fold(open?.second ?: BigDecimal.ZERO, BigDecimal::add)
            if (change.signum() == 0) null else movement to change
        }
        return Course(subject, of, start = of.fold(BigDecimal.ZERO) { sum, wallet -> sum + startOf(wallet) }, changes)
    }

    /** The first one that [isNews], and one below zero before any other. */
    private fun shortfallIn(course: Course, isNews: (Shortfall) -> Boolean = { true }): Shortfall? {
        if (course.isBlank) return null
        val limits = listOfNotNull(
            // What is below zero is worse, also when the account is low some days before
            Shortfall.Level.ZERO to BigDecimal.ZERO,
            course.wallets.singleOrNull()?.lowBalance?.let { Shortfall.Level.LOW to it }
        )
        return limits.firstNotNullOfOrNull { (level, limit) -> daysBelow(limit, course).map { shortfall(course, level, limit, it) }.firstOrNull(isNews) }
    }

    private fun shortfall(course: Course, level: Shortfall.Level, limit: BigDecimal, day: Long): Shortfall {
        val atEnd = course.atEnd
        val missing = limit - atEnd.getValue(day)
        val worst = atEnd.tailMap(day).entries.takeWhile { it.value < limit }.minBy { it.value }
        val steps = course.changes.filter { it.first.day <= worst.key }.map { (movement, change) ->
            Shortfall.Step(movement.planned, movement.day, change, atEnd.getValue(movement.day), movement.isConverted)
        }
        return Shortfall(
            subject = course.subject,
            level = level,
            day = day,
            missing = missing,
            worst = Shortfall.Missing(worst.key, limit - worst.value).takeIf { it.day > day },
            balance = course.start,
            steps = steps,
            notCounted = owedToUser(course.subject.currency, until = day),
            isDoubtful = hasUsualIncome(course.wallets.mapTo(mutableSetOf()) { it.id }, until = day, atLeast = limit - worst.value)
        )
    }

    /** The days at whose end there is less than [limit], each after there was enough. */
    private fun daysBelow(limit: BigDecimal, course: Course): Sequence<Long> {
        val before = sequenceOf(course.start) + course.atEnd.values.asSequence()
        return course.atEnd.entries.asSequence().zip(before).filter { (end, before) -> before >= limit && end.value < limit }.map { (end, _) -> end.key }
    }

    /** What is there without what is still to come, and without what the app has added by itself today: that is to be told as well. */
    private fun startOf(wallet: Wallet): BigDecimal = wallet.balance - (toCome[wallet.id] ?: BigDecimal.ZERO)

    private val later = sources.entries.filter { LocalDays.number(it.timestamp) > today }

    private val bookedToday = sources.entries.filter { entry ->
        LocalDays.number(entry.timestamp) <= today && LocalDays.number(entry.createdAt) == today && rules.any { it.hasAdded(entry) }
    }

    private val toCome = (later + bookedToday).changesByWallet()

    /** Whether the app has added it by itself. Such an entry is not marked, but it is on the very moment of a date. */
    private fun RecurringTransaction.hasAdded(entry: Transaction): Boolean = !asksFirst && type == entry.type &&
        categoryId == entry.categoryId && fromWalletId == entry.fromWalletId && toWalletId == entry.toWalletId &&
        generateSequence(nextIndex - 1) { it - 1 }.takeWhile { it >= 0 }.map(::dateOf).takeWhile { it >= entry.timestamp }.any { it == entry.timestamp }

    /** A savings goal can't be overdrawn: what finds too little in it is not booked. */
    private fun withoutWaitingForGoals(movements: List<Movement>): List<Movement> {
        val inGoals = sources.wallets.filter { it.isGoal }.associateTo(mutableMapOf()) { it.id to startOf(it) }
        return movements.groupBy { it.day }.toSortedMap().values.flatMap { ofDay ->
            // What goes into a goal on that day is there by its end
            val (others, fromGoals) = ofDay.partition { it.goalId == null }
            fun book(movement: Movement) = movement.changes.forEach { (id, change) -> inGoals.computeIfPresent(id) { _, balance -> balance + change } }
            others.onEach(::book) + fromGoals.filter { movement ->
                val isEnough = (inGoals[movement.goalId] ?: BigDecimal.ZERO) + (movement.changes[movement.goalId] ?: BigDecimal.ZERO) >= BigDecimal.ZERO
                if (isEnough) book(movement)
                isEnough
            }
        }
    }

    // What is planned

    /** Filled while the plans are gone through. Whoever says that nothing is missing has to name it. */
    private val notCounted = mutableListOf<PlannedMoney>()

    /** The days that count, with what each of them costs. What has passed counts today. */
    private fun datesOf(rule: RecurringTransaction): List<Pair<Long, BigDecimal>> {
        val (passed, toCome) = rule.openDates(until = LocalDays.start(lastDay), limit = MOST_DATES)
            .map { LocalDays.number(it.value) to rule.amountOf(it.index) }.partition { (day, _) -> day < today }
        // What the app adds by itself it will add with every date
        val waiting = if (rule.asksFirst) passed.takeLast(1).filter { (day, _) -> isOpen(day) } else passed
        if (waiting.size < passed.size && rule.type != TransactionType.INCOME) leaveOut(PlannedMoney.Source.Rule(rule, categories[rule.categoryId], wallets[rule.toWalletId]), passed.first(), wallets[rule.fromWalletId]?.currency.orEmpty())
        return waiting.map { (_, amount) -> today to amount } + toCome
    }

    /** What was to be paid on a day, with its amount, and does not count. */
    private fun leaveOut(source: PlannedMoney.Source, planned: Pair<Long, BigDecimal>, currency: String) {
        notCounted += money(source, planned.first, planned.second, currency)
    }

    private fun isOpen(day: Long): Boolean = day >= today - WAITS

    private fun ofRules(): List<Movement> = rules.flatMap { rule ->
        val from = wallets[rule.fromWalletId]
        val to = wallets[rule.toWalletId]
        val currency = (if (rule.type == TransactionType.INCOME) to else from)?.currency ?: return@flatMap emptyList()
        datesOf(rule).mapNotNull { (day, amount) ->
            // Without a rate the app can't book the transfer
            val arrives = if (to == null) null else convert(amount, currency, to.currency)
            if (to != null && arrives == null) {
                leaveOut(PlannedMoney.Source.Rule(rule, categories[rule.categoryId], to), day to amount, currency)
                return@mapNotNull null
            }
            Movement(
                day = day,
                planned = money(PlannedMoney.Source.Rule(rule, categories[rule.categoryId], to), day, amount, currency),
                changes = listOfNotNull(
                    from?.takeIf { rule.type != TransactionType.INCOME }?.let { it.id to amount.negate() },
                    if (to != null && arrives != null && rule.type != TransactionType.EXPENSE) to.id to arrives else null
                ).toMap(),
                isConverted = to != null && to.currency != currency,
                goalId = from?.takeIf { it.isGoal }?.id
            )
        }
    }

    private fun ofLater(): List<Movement> = later.map(::ofEntry)

    private fun ofEntry(entry: Transaction): Movement {
        val day = maxOf(LocalDays.number(entry.timestamp), today)
        val currency = wallets[if (entry.type == TransactionType.INCOME) entry.toWalletId else entry.fromWalletId]?.currency ?: entry.originalCurrency
        return Movement(
            day = day,
            planned = money(PlannedMoney.Source.Entry(entry, categories[entry.categoryId], wallets[entry.toWalletId]), day, entry.amount, currency),
            changes = listOf(entry).changesByWallet()
        )
    }

    private fun ofDebts(): List<Movement> = sources.debts.filter { !it.isSettled && it.debt.direction == DebtDirection.BORROWED }.mapNotNull { item ->
        val due = item.debt.dueDate?.let { LocalDays.number(it) }?.takeIf { it <= lastDay } ?: return@mapNotNull null
        if (!isOpen(due)) {
            leaveOut(PlannedMoney.Source.Debt(item.debt), due to item.remaining, item.debt.currency)
            return@mapNotNull null
        }
        open(PlannedMoney.Source.Debt(item.debt), maxOf(due, today), item.remaining.negate(), item.debt.currency)
    }

    private fun ofItems(): List<Movement> = sources.items.mapNotNull { item ->
        val day = maxOf(item.day, today)
        val source = PlannedMoney.Source.Item(item)
        if (!isOpen(item.day)) {
            if (!item.isIncome) leaveOut(source, item.day to item.amount, item.currency)
            return@mapNotNull null
        }
        val change = if (item.isIncome) item.amount else item.amount.negate()
        val wallet = wallets[item.walletId] ?: return@mapNotNull open(source, day, change, item.currency)
        val inWallet = convert(change, item.currency, wallet.currency)
        if (inWallet == null) {
            if (!item.isIncome) leaveOut(source, day to item.amount, item.currency)
            return@mapNotNull null
        }
        Movement(day, money(source, day, item.amount, item.currency), mapOf(wallet.id to inWallet), isConverted = wallet.currency != item.currency)
    }

    /** What nobody has named an account for. Null, and not counted, when no everyday money is known that it could come out of. */
    private fun open(source: PlannedMoney.Source, day: Long, change: BigDecimal, currency: String): Movement? {
        val payIn = currency.takeIf { it in everyday } ?: default?.code?.takeIf { it in everyday }
        val amount = payIn?.let { convert(change, currency, it) }
        if (payIn == null || amount == null) {
            if (change.signum() < 0) leaveOut(source, day to change.abs(), currency)
            return null
        }
        return Movement(day, money(source, day, change.abs(), currency), open = payIn to amount, isConverted = payIn != currency)
    }

    private fun ofCards(): List<Movement> {
        val (dated, undated) = sources.wallets.filter { it.isCard && it.isInTotal }.partition { it.dueDay != null && CardBills.calendarOf(it) != null }
        undated.filter { card -> startOf(card).signum() < 0 || rules.any { it.fromWalletId == card.id && datesOf(it).isNotEmpty() } }
            .forEach { leaveOut(PlannedMoney.Source.Card(it, null), today to startOf(it).abs(), it.currency) }
        return dated.flatMap(::ofCard)
    }

    /** The bills of the card, each less what is planned to be paid for it by then or a little later. */
    private fun ofCard(card: Wallet): List<Movement> {
        val planned = rules.filter { it.fromWalletId == card.id || it.toWalletId == card.id }.flatMap { rule ->
            datesOf(rule).mapNotNull { (day, amount) -> effectOf(rule, amount, card)?.let { CardChange(day, it) } }
        } + sources.items.filter { it.walletId == card.id && isOpen(it.day) }.mapNotNull { item ->
            convert(item.amount, item.currency, card.currency)?.let { CardChange(maxOf(item.day, today), if (item.isIncome) it else it.negate()) }
        }
        val changes = sources.cards[card.id].orEmpty() + planned
        val paidUntilThen = mutableListOf<CardChange>()
        return CardBills.of(card, changes.filter { it.amount.signum() < 0 || it.day <= today }, today).bills.mapNotNull { bill -> bill.dueDay?.let { it to bill.closingDay } }
            .filter { (due, _) -> due <= lastDay }
            .mapNotNull { (due, closing) ->
                val known = changes.filter { it.amount.signum() < 0 || it.day <= due + WAITS } + paidUntilThen
                val bill = CardBills.of(card, known, today).bills.firstOrNull { it.closingDay == closing && !it.isPaid } ?: return@mapNotNull null
                val day = maxOf(due, today)
                // The next bills are not to pay for this one
                paidUntilThen += CardChange(day, bill.open)
                if (isOpen(due)) {
                    open(PlannedMoney.Source.Card(card, bill), day, bill.open.negate(), card.currency)
                } else {
                    leaveOut(PlannedMoney.Source.Card(card, bill), due to bill.open, card.currency)
                    null
                }
            }
    }

    /** What one date of the rule does to the card. Null when nobody knows how much of another currency arrives. */
    private fun effectOf(rule: RecurringTransaction, amount: BigDecimal, card: Wallet): BigDecimal? = when {
        rule.fromWalletId == card.id -> amount.negate()
        rule.type == TransactionType.INCOME -> amount
        else -> wallets[rule.fromWalletId]?.currency?.let { convert(amount, it, card.currency) }
    }

    // What does not count

    private fun owedToUser(currency: String, until: Long): List<PlannedMoney> = sources.debts
        .filter { !it.isSettled && it.debt.direction == DebtDirection.LENT && it.debt.currency == currency }
        .mapNotNull { item ->
            val due = item.debt.dueDate?.let { LocalDays.number(it) }?.takeIf { it in today..until } ?: return@mapNotNull null
            money(PlannedMoney.Source.Debt(item.debt), due, item.remaining, currency)
        }

    private val unplanned by lazy {
        sources.entries
            .filter { LocalDays.number(it.timestamp) <= today && it.type != TransactionType.EXPENSE && it.categoryId !in SystemCategories.notInReports }
            .withoutThoseOf(sources.rules, since = LocalDays.start(firstDay(today)))
    }

    /** Whether [atLeast] so much has come into these wallets between now and [until], one month ago and two months ago, that is in no plan. */
    private fun hasUsualIncome(ids: Set<String>, until: Long, atLeast: BigDecimal): Boolean = until > today && (1..MONTHS_BACK).all { months ->
        val days = monthsBefore(today + 1, months)..monthsBefore(until, months)
        unplanned.filter { it.toWalletId in ids && it.fromWalletId !in ids && LocalDays.number(it.timestamp) in days }
            .fold(BigDecimal.ZERO) { sum, entry -> sum + (entry.destinationAmount ?: entry.amount) } >= atLeast
    }

    private fun convert(amount: BigDecimal, from: String, to: String): BigDecimal? =
        if (from == to) amount else currencies[to]?.let { currencies[from]?.convert(amount, it) }

    private fun money(source: PlannedMoney.Source, day: Long, amount: BigDecimal, currency: String) = PlannedMoney(
        source = source,
        days = listOf(day),
        amount = amount,
        currency = currency,
        unit = currencies[currency]?.unit ?: MoneyUnit.ofCode(currency),
        inDefault = default?.let { convert(amount, currency, it.code) }
    )

    companion object {
        /** From one salary to the one after the next. */
        const val DAYS_AHEAD = 35L

        /** For so many days what has passed without an answer still counts. */
        const val WAITS = 7L

        private const val MONTHS_BACK = 2

        /** More than a daily one has in this time, after as many that are still waiting as the app adds by itself. */
        private const val MOST_DATES = BacklogRule.MAX_DATES + 50

        /** The first day whose transactions matter. */
        fun firstDay(today: Long): Long = monthsBefore(today, MONTHS_BACK)

        /** The same day of an earlier month, or its last one. */
        private fun monthsBefore(day: Long, months: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = day * LocalDays.DAY_MILLIS
            add(Calendar.MONTH, -months)
        }.timeInMillis.floorDiv(LocalDays.DAY_MILLIS)
    }
}
