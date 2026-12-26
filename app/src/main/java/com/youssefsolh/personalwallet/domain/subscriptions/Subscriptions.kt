package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.math.BigDecimal
import java.math.RoundingMode

/** What the subscriptions cost. Everything in it is "about": prices change, and other currencies are converted at the saved rates. */
data class Subscriptions(
    /** Any moment of the day it was worked out for. */
    val now: Long,
    /** How amounts of the default currency are written. */
    val unit: MoneyUnit,
    /** What costs most in a year comes first. */
    val active: List<Subscription> = emptyList(),
    val paused: List<Subscription> = emptyList(),
    /** The one that ended last comes first. */
    val ended: List<Subscription> = emptyList(),
    /** Recurring expenses that look like one, until the user has said yes or no. */
    val suggested: List<Subscription> = emptyList()
) {
    /** What the active ones cost in the default currency, those included whose free trial still runs. */
    val perYear: BigDecimal = active.mapNotNull { it.yearlyInDefault }.fold(BigDecimal.ZERO, BigDecimal::add)

    /** Rounded once, so twelve months can differ from the year by a cent. */
    val perMonth: BigDecimal get() = perYear.divide(TWELVE, unit.decimals, RoundingMode.HALF_UP)

    /** The codes of currencies nobody knows the worth of. What costs something in them is in no sum. */
    val withoutRate: List<String> get() = active.filter { it.yearlyInDefault == null }.map { it.currency }.distinct().sorted()

    val isEmpty: Boolean get() = active.isEmpty() && paused.isEmpty() && ended.isEmpty() && suggested.isEmpty()

    /** Something costs less or more than twelve months of it would, or is converted. */
    val isAbout: Boolean get() = active.any { it.yearlyInDefault != null && (it.isConverted || it.rule.frequency !in EXACT) }

    private companion object {
        val TWELVE = BigDecimal(12)
        val EXACT = setOf(RecurrenceFrequency.MONTHLY, RecurrenceFrequency.YEARLY)
    }
}

data class Subscription(
    val rule: RecurringTransaction,
    /** The category and the wallet are null when they no longer exist. */
    val category: Category?,
    val wallet: Wallet?,
    /** The code of the currency it is paid in. */
    val currency: String,
    val yearly: BigDecimal,
    /** Null without an exchange rate. */
    val yearlyInDefault: BigDecimal?,
    val isConverted: Boolean = false,
    /** The last day that costs nothing, as long as it has not passed. A number as in LocalDays. */
    val trialEndsOn: Long? = null,
    /** What was paid last, when that is not the price: it may be the new one. */
    val otherPrice: OtherPrice? = null
) {
    /** What was paid for the date with the number [index] of the rule. */
    data class OtherPrice(val amount: BigDecimal, val index: Int)
}

/** The rules of subscriptions that need nothing but one recurring transaction. */
object SubscriptionRules {
    /** So many days before the end of a free trial there is still time to end it. */
    const val TRIAL_DAYS_BEFORE = 3L

    /** Paying back a loan recurs, but nobody subscribes to it. */
    private const val LOAN_REPAID = SystemCategories.LOAN_REPAID

    /** Whether the user can call it a subscription at all. */
    fun canBe(rule: RecurringTransaction): Boolean =
        rule.type == TransactionType.EXPENSE && rule.instalmentTotal == null && canBeIn(rule.categoryId)

    fun canBeIn(categoryId: String): Boolean = categoryId != LOAN_REPAID

    /** What it costs in a year, in its own currency. A year has 52 weeks and 365 days here. */
    fun yearly(amount: BigDecimal, frequency: RecurrenceFrequency): BigDecimal = amount * BigDecimal(
        when (frequency) {
            RecurrenceFrequency.DAILY -> 365
            RecurrenceFrequency.WEEKLY -> 52
            RecurrenceFrequency.EVERY_TWO_WEEKS -> 26
            RecurrenceFrequency.MONTHLY -> 12
            RecurrenceFrequency.YEARLY -> 1
        }
    )

    /** The last day of its free trial, as long as that has not passed and somebody still has to pay afterwards. */
    fun runningTrial(rule: RecurringTransaction, today: Long): Long? =
        rule.trialEndsOn?.takeIf { rule.isSubscription && !rule.isPaused && !rule.hasEnded && it >= today }

    /** Whether it is time to say that the free trial ends. */
    fun isTrialEnding(rule: RecurringTransaction, today: Long): Boolean = runningTrial(rule, today).let { it != null && it - today <= TRIAL_DAYS_BEFORE }

    /**
     * The rule with the price that holds from its date number [index] on. What it cost before is kept, but only a price
     * that somebody has paid: correcting a slip is no change of the price, and neither is going back to the old one.
     */
    fun withPrice(rule: RecurringTransaction, price: BigDecimal, index: Int): RecurringTransaction {
        if (price.compareTo(rule.amount) == 0) return rule
        val changedOn = rule.amountChangedOn
        val wasPaid = index > 0 && (changedOn == null || LocalDays.number(rule.dateOf(index - 1)) >= changedOn)
        val before = (if (wasPaid) rule.amount else rule.previousAmount)?.takeIf { it.compareTo(price) != 0 }
        return rule.copy(
            amount = price,
            previousAmount = before,
            amountChangedOn = if (before == null) null else LocalDays.number(rule.dateOf(index))
        )
    }

    /** The rule after the user has said that it is over: none of its dates comes any more, and it stays as history. */
    fun ended(rule: RecurringTransaction, now: Long): RecurringTransaction =
        rule.copy(endDate = LocalDays.end(minOf(LocalDays.number(now), LocalDays.number(rule.nextDate) - 1)), updatedAt = now)
}

/** Puts together what the page of the subscriptions shows. */
class SubscriptionList(
    private val now: Long,
    private val currencies: List<Currency>,
    categories: List<Category>,
    wallets: List<Wallet>
) {
    private val today = LocalDays.number(now)
    private val default = currencies.firstOrNull { it.isDefault }
    private val categories = categories.associateBy { it.id }
    private val wallets = wallets.associateBy { it.id }

    /** [declined] are the ids of rules that the user has said not to be one. [entries] are what was spent in the last time. */
    fun of(rules: List<RecurringTransaction>, declined: Set<String> = emptySet(), entries: List<Transaction> = emptyList()): Subscriptions {
        val (stopped, active) = rules.filter { it.isSubscription && SubscriptionRules.canBe(it) }.partition { it.isPaused || it.hasEnded }
        val (ended, paused) = stopped.partition { it.hasEnded }
        return Subscriptions(
            now = now,
            unit = default?.unit ?: MoneyUnit(symbol = ""),
            active = active.map { rule -> subscription(rule).let { it.copy(otherPrice = otherPrice(rule, entries)) } }.mostExpensiveFirst(),
            paused = paused.map(::subscription).mostExpensiveFirst(),
            ended = ended.map(::subscription).sortedByDescending { it.rule.endDate },
            suggested = rules
                .filter { !it.isSubscription && it.id !in declined && !it.isPaused && !it.hasEnded && LikelySubscriptions.isLikely(it, categories[it.categoryId]) }
                .map(::subscription).mostExpensiveFirst()
        )
    }

    /** What nobody knows the worth of comes last. */
    private fun List<Subscription>.mostExpensiveFirst() =
        sortedWith(compareByDescending(nullsFirst<BigDecimal>()) { it: Subscription -> it.yearlyInDefault }.thenBy { it.rule.description.lowercase() }.thenBy { it.rule.id })

    private fun subscription(rule: RecurringTransaction): Subscription {
        val wallet = wallets[rule.fromWalletId]
        val currency = wallet?.currency ?: default?.code.orEmpty()
        val yearly = SubscriptionRules.yearly(rule.amount, rule.frequency)
        return Subscription(
            rule = rule,
            category = categories[rule.categoryId],
            wallet = wallet,
            currency = currency,
            yearly = yearly,
            yearlyInDefault = default?.let { target -> currencies.find { it.code == currency }?.convert(yearly, target) },
            isConverted = currency != default?.code,
            trialEndsOn = SubscriptionRules.runningTrial(rule, today)
        )
    }

    /**
     * What the app has added is corrected by the user when the price has gone up. The entry does not know its rule, so it is
     * told by what they share. Without a description too many others share it.
     */
    private fun otherPrice(rule: RecurringTransaction, entries: List<Transaction>): Subscription.OtherPrice? {
        val index = rule.nextIndex - 1
        val name = rule.description.trim()
        if (index < 0 || name.isEmpty()) return null
        val since = LocalDays.number(rule.dateOf(index))
        if (rule.amountChangedOn.let { it != null && it > since }) return null
        return entries
            .filter {
                it.type == TransactionType.EXPENSE && it.categoryId == rule.categoryId && it.fromWalletId == rule.fromWalletId &&
                    it.description.trim().equals(name, ignoreCase = true) && LocalDays.number(it.timestamp) in since..today
            }
            // Two of them are two things with one name
            .singleOrNull()?.amount?.takeIf { it.compareTo(rule.amount) != 0 }?.let { Subscription.OtherPrice(it, index) }
    }
}
