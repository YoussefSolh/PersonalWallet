package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal

/**
 * Without the entries the app booked itself for a recurring transaction: nobody needs help with
 * writing those down. They are not marked, so they are told by what they share with the rule. The
 * amount only counts where there is no description, because it may have changed over time.
 */
fun List<PastEntry>.withoutBookedBy(rules: List<RecurringTransaction>): List<PastEntry> =
    if (rules.isEmpty()) this else filterNot { entry -> rules.any { it.couldHaveBooked(entry) } }

/** The payment of a loan is two transactions, and its interest stands in an ordinary category. */
private fun RecurringTransaction.booksIn(categoryId: String): Boolean =
    categoryId == this.categoryId || this.categoryId == SystemCategories.LOAN_REPAID && categoryId == DefaultCategories.LOANS

private fun RecurringTransaction.couldHaveBooked(entry: PastEntry): Boolean =
    couldHaveBooked(entry.type, entry.categoryId, entry.description, entry.amount)

private fun RecurringTransaction.couldHaveBooked(type: TransactionType, categoryId: String, description: String, amount: BigDecimal): Boolean {
    if (type != this.type || !booksIn(categoryId)) return false
    val name = this.description.trim()
    return name.equals(description.trim(), ignoreCase = true) && (name.isNotEmpty() || amount.compareTo(this.amount) == 0 || isRestOfPrice(amount))
}

/** Whether it is what some number of instalments leaves of the price: the last one, or all that was paid at once. */
private fun RecurringTransaction.isRestOfPrice(paid: BigDecimal): Boolean {
    val total = instalmentTotal ?: return false
    return (1 until (times ?: 0)).any { done -> paid.compareTo(total - amount * done.toBigDecimal()) == 0 }
}

/**
 * The same for transactions of the time from [since] on. What stands on a day and at a time of the rule is from it as
 * well, whatever it cost: a bill without a description may have been confirmed with another amount.
 */
fun List<Transaction>.withoutThoseOf(rules: List<RecurringTransaction>, since: Long): List<Transaction> {
    val dates = rules.associateWith { rule ->
        generateSequence(rule.nextIndex - 1) { it - 1 }.takeWhile { it >= 0 }.map(rule::dateOf).takeWhile { it >= since }.toSet()
    }
    return filterNot { transaction ->
        dates.any { (rule, days) ->
            rule.couldHaveBooked(transaction.type, transaction.categoryId, transaction.description, transaction.amount) ||
                transaction.timestamp in days && transaction.type == rule.type && rule.booksIn(transaction.categoryId) &&
                transaction.fromWalletId == rule.fromWalletId
        }
    }
}
