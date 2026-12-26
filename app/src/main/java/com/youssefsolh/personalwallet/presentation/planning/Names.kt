package com.youssefsolh.personalwallet.presentation.planning

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.nameText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.util.Locale

/** What a category is called: translated for a built-in one, as typed for one of the user's own. */
private fun categoryName(id: String, category: Category?): UiText {
    val builtIn = builtInCategoryNameRes(id)
    return when {
        builtIn != null -> uiText(builtIn)
        category != null && category.name.isNotBlank() -> UiText.Plain(category.name)
        else -> uiText(R.string.category_unknown)
    }
}

/** When a bill or a debt is due, seen from today: [daysLeft] is 0 today and below that when the day has passed. */
fun dueText(date: Long, daysLeft: Int, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): UiText = when {
    daysLeft == 0 -> uiText(R.string.bill_due_today)
    daysLeft == 1 -> uiText(R.string.bill_due_tomorrow)
    daysLeft < 0 -> uiText(R.string.bill_due_since, formatDate(date, locale))
    else -> uiText(R.string.bill_due_on, formatDate(date, locale))
}

/** When a recurring transaction comes next. One that asks first is due that day; a salary just comes. */
fun nextText(
    rule: RecurringTransaction,
    daysLeft: Int,
    locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
): UiText = when {
    rule.asksFirst -> dueText(rule.nextDate, daysLeft, locale)
    daysLeft == 0 -> uiText(R.string.day_today)
    daysLeft == 1 -> uiText(R.string.day_tomorrow)
    else -> uiText(R.string.recurring_next, formatDate(rule.nextDate, locale))
}

/** What a budget is for. */
fun budgetName(status: BudgetStatus): UiText = budgetName(status.budget, status.category)

fun budgetName(budget: Budget, category: Category?): UiText =
    if (budget.isForAllSpending) uiText(R.string.budget_all_spending) else categoryName(budget.categoryId, category)

/**
 * What a bill or a recurring transaction is called: what the user wrote, or what kind it is. A
 * transfer without a description is known by where it goes.
 */
fun ruleName(rule: RecurringTransaction, category: Category?, toWallet: Wallet?): UiText =
    entryName(rule.description, rule.type, rule.categoryId, category, toWallet)

/** The same for a transaction. */
fun entryName(transaction: Transaction, category: Category?, toWallet: Wallet?): UiText =
    if (transaction.isTransferFee && transaction.description.isBlank()) {
        uiText(R.string.fee_title)
    } else {
        entryName(transaction.description, transaction.type, transaction.categoryId, category, toWallet)
    }

private fun entryName(
    description: String,
    type: TransactionType,
    categoryId: String,
    category: Category?,
    toWallet: Wallet?
): UiText = when {
    description.isNotBlank() -> UiText.Plain(description)
    type == TransactionType.TRANSFER ->
        uiText(R.string.transaction_transfer_to, toWallet?.nameText ?: uiText(R.string.wallet_deleted_name))
    else -> categoryName(categoryId, category)
}
