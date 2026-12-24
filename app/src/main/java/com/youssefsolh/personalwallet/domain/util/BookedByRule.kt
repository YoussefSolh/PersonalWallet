package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction

/**
 * Without the entries the app booked itself for a recurring transaction: nobody needs help with
 * writing those down. They are not marked, so they are told by what they share with the rule. The
 * amount only counts where there is no description, because it may have changed over time.
 */
fun List<PastEntry>.withoutBookedBy(rules: List<RecurringTransaction>): List<PastEntry> =
    if (rules.isEmpty()) this else filterNot { entry -> rules.any { it.couldHaveBooked(entry) } }

private fun RecurringTransaction.couldHaveBooked(entry: PastEntry): Boolean {
    if (type != entry.type || categoryId != entry.categoryId) return false
    val name = description.trim()
    return name.equals(entry.description.trim(), ignoreCase = true) &&
        (name.isNotEmpty() || amount.compareTo(entry.amount) == 0)
}
