package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.presentation.viewmodel.TransactionPeriod

@StringRes
fun TransactionType.labelRes(): Int = when (this) {
    TransactionType.INCOME -> R.string.type_income
    TransactionType.EXPENSE -> R.string.type_expense
    TransactionType.TRANSFER -> R.string.type_transfer
}

/**
 * The built-in categories are stored with English names. Their ids are fixed, so the
 * name shown comes from the string resources and can be translated. Returns null for
 * a category the user created.
 */
@StringRes
fun builtInCategoryNameRes(categoryId: String): Int? = when (categoryId) {
    SystemCategories.TRANSFER, SystemCategories.LEGACY_DEFAULT -> R.string.category_transfer
    SystemCategories.SETTLEMENT -> R.string.category_settlement
    SystemCategories.ADJUSTMENT_INCOME, SystemCategories.ADJUSTMENT_EXPENSE -> R.string.category_adjustment
    SystemCategories.DEBT_LENT -> R.string.category_debt_lent
    SystemCategories.DEBT_BORROWED -> R.string.category_debt_borrowed
    SystemCategories.DEBT_REPAID_TO_ME -> R.string.category_debt_repaid_to_me
    SystemCategories.DEBT_REPAID_BY_ME -> R.string.category_debt_repaid_by_me
    "income_salary" -> R.string.category_income_salary
    "income_freelance" -> R.string.category_income_freelance
    "income_investment" -> R.string.category_income_investment
    "income_gift" -> R.string.category_income_gift
    "income_bonus" -> R.string.category_income_bonus
    "income_rental" -> R.string.category_income_rental
    "income_refund" -> R.string.category_income_refund
    "income_other" -> R.string.category_income_other
    "expense_rent" -> R.string.category_expense_rent
    "expense_food" -> R.string.category_expense_food
    "expense_groceries" -> R.string.category_expense_groceries
    "expense_transport" -> R.string.category_expense_transport
    "expense_utilities" -> R.string.category_expense_utilities
    "expense_entertainment" -> R.string.category_expense_entertainment
    "expense_shopping" -> R.string.category_expense_shopping
    "expense_health" -> R.string.category_expense_health
    "expense_education" -> R.string.category_expense_education
    "expense_travel" -> R.string.category_expense_travel
    "expense_bills" -> R.string.category_expense_bills
    "expense_fitness" -> R.string.category_expense_fitness
    "expense_pets" -> R.string.category_expense_pets
    "expense_home" -> R.string.category_expense_home
    "expense_subscriptions" -> R.string.category_expense_subscriptions
    "expense_insurance" -> R.string.category_expense_insurance
    "expense_personal_care" -> R.string.category_expense_personal_care
    "expense_clothing" -> R.string.category_expense_clothing
    "expense_fuel" -> R.string.category_expense_fuel
    "expense_internet" -> R.string.category_expense_internet
    "expense_coffee" -> R.string.category_expense_coffee
    "expense_gifts" -> R.string.category_expense_gifts
    "expense_charity" -> R.string.category_expense_charity
    "expense_car_maintenance" -> R.string.category_expense_car_maintenance
    "expense_restaurants" -> R.string.category_expense_restaurants
    "expense_loans" -> R.string.category_expense_loans
    "expense_savings" -> R.string.category_expense_savings
    "expense_children" -> R.string.category_expense_children
    "expense_business" -> R.string.category_expense_business
    "expense_parking" -> R.string.category_expense_parking
    "expense_laundry" -> R.string.category_expense_laundry
    "expense_books" -> R.string.category_expense_books
    "expense_furniture" -> R.string.category_expense_furniture
    "expense_taxes" -> R.string.category_expense_taxes
    "expense_other" -> R.string.category_expense_other
    else -> null
}

/** The name to show for a category: translated for built-in ones, as typed for the user's own. */
@Composable
fun categoryDisplayName(categoryId: String?, storedName: String?): String {
    val builtIn = categoryId?.let { builtInCategoryNameRes(it) }
    return when {
        builtIn != null -> stringResource(builtIn)
        !storedName.isNullOrBlank() -> storedName
        else -> stringResource(R.string.category_unknown)
    }
}

@Composable
fun Category.displayName(): String = categoryDisplayName(id, name)

@Composable
fun TransactionPeriod.label(): String = when (this) {
    TransactionPeriod.ALL -> stringResource(R.string.period_all)
    TransactionPeriod.THIS_MONTH -> stringResource(R.string.period_this_month)
    TransactionPeriod.LAST_30_DAYS -> stringResource(R.string.period_last_30_days, 30)
    TransactionPeriod.THIS_YEAR -> stringResource(R.string.period_this_year)
}

/** "Transfer to Savings" or "Transfer from Savings", from the side of the wallet the row is in. */
@Composable
fun transferLabel(row: TransactionWithCategory): String {
    val otherWallet = row.otherWalletName ?: stringResource(R.string.wallet_deleted_name)
    return stringResource(
        if (row.isIncoming) R.string.transaction_transfer_from else R.string.transaction_transfer_to,
        otherWallet
    )
}

/** What kind of transaction a row is: its category, or the direction of a transfer. */
@Composable
fun transactionKind(row: TransactionWithCategory): String =
    if (row.transaction.type == TransactionType.TRANSFER && row.transaction.categoryId != SystemCategories.SETTLEMENT) {
        transferLabel(row)
    } else {
        categoryDisplayName(row.transaction.categoryId, row.category?.name)
    }

/**
 * The main line for a transaction in a list: what the user wrote, or what kind of
 * transaction it is when they wrote nothing.
 */
@Composable
fun transactionTitle(row: TransactionWithCategory): String {
    val description = row.transaction.userDescription
    return when {
        description.isEmpty() -> transactionKind(row)
        row.transaction.categoryId == SystemCategories.SETTLEMENT ->
            stringResource(R.string.transaction_settlement_of, description)
        else -> description
    }
}

/** The second line: the kind (unless the title already says it), a debt's status, and the date. */
@Composable
fun transactionSubtitle(row: TransactionWithCategory): String {
    val transaction = row.transaction
    val kind = if (transaction.userDescription.isNotEmpty() && transaction.categoryId != SystemCategories.SETTLEMENT) {
        transactionKind(row)
    } else {
        null
    }
    val debtStatus = if (transaction.isDebt) {
        stringResource(if (transaction.debtSettled) R.string.transaction_debt_settled else R.string.transaction_debt_open)
    } else {
        null
    }
    return listOfNotNull(kind, debtStatus, formatDate(transaction.timestamp).replace(' ', NO_BREAK_SPACE))
        .joinToString(" · ")
}

/** Keeps a date on one line where the text around it wraps. */
private const val NO_BREAK_SPACE = '\u00A0'
