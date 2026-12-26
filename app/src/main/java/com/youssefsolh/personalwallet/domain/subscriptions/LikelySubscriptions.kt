package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.util.forSearch

/**
 * Finds the recurring expenses that may be subscriptions, by their category and by what the user calls them. It is only asked
 * for a suggestion: rent, insurance and electricity recur as well, and only the user knows what counts for them.
 */
object LikelySubscriptions {
    private const val SUBSCRIPTIONS = "expense_subscriptions"

    /** What recurs in these is mostly one. */
    private val categories = setOf(SUBSCRIPTIONS, "expense_fitness", "expense_entertainment", "expense_books")

    /** Never one, whatever it is called. */
    private val others = setOf("expense_rent", "expense_insurance", "expense_loans", "expense_taxes", "expense_savings", "expense_charity")

    fun isLikely(rule: RecurringTransaction, category: Category?): Boolean {
        if (!SubscriptionRules.canBe(rule) || rule.frequency == RecurrenceFrequency.DAILY || rule.categoryId in others) return false
        return rule.categoryId in categories || category?.parentId in categories || namesOne(rule.description) || category?.name.orEmpty().let(::namesOne)
    }

    private fun namesOne(text: String): Boolean {
        val plain = text.forSearch()
        if (plain.isEmpty()) return false
        val padded = plain.map { if (it.isLetterOrDigit() || Character.getType(it).toByte() in MARKS) it else ' ' }.joinToString("", " ", " ")
        return words.any { " $it " in padded } || parts.any { it in plain }
    }

    /** The vowels of Hindi and Bengali are signs of their own. */
    private val MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK)

    /** Whole words. */
    private val words = listOf(
        "abo", "membership", "premium", "streaming", "gym", "vpn", "cloud",
        "netflix", "spotify", "youtube", "disney", "hbo", "hulu", "icloud", "google one", "microsoft 365", "office 365", "amazon prime", "prime video",
        "apple music", "apple tv", "deezer", "tidal", "audible", "kindle unlimited", "adobe", "canva", "dropbox", "playstation plus", "game pass",
        "crunchyroll", "duolingo", "patreon", "paramount", "shahid", "anghami", "hotstar", "bilibili"
    ).map { it.forSearch() }

    /** Parts of words, because languages put endings on them or write without spaces. */
    private val parts = listOf(
        "subscription", "abonnement", "suscripcion", "assinatura", "mensalidade", "подписк", "абонемент", "langganan", "berlangganan",
        "اشتراك", "সাবস্ক্রিপশন", "সদস্যপদ", "सब्सक्रिप्शन", "सदस्यता", "订阅", "会员"
    ).map { it.forSearch() }
}
