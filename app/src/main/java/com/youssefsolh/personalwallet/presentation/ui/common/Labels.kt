package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isSplit
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons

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
    SystemCategories.CIRCLE_PAID_IN -> R.string.category_circle_paid_in
    SystemCategories.CIRCLE_POT -> R.string.category_circle_pot
    SystemCategories.LOAN_RECEIVED -> R.string.category_loan_received
    SystemCategories.LOAN_REPAID -> R.string.category_loan_repaid
    "income_salary" -> R.string.category_income_salary
    "income_freelance" -> R.string.category_income_freelance
    "income_investment" -> R.string.category_income_investment
    "income_gift" -> R.string.category_income_gift
    "income_bonus" -> R.string.category_income_bonus
    "income_rental" -> R.string.category_income_rental
    "income_refund" -> R.string.category_income_refund
    DefaultCategories.INTEREST -> R.string.category_income_interest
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

/**
 * What a wallet is called on a screen. A savings goal is stored as "🏖️ Holiday". Where icons are drawn, no text shows the
 * emoji: only the name is left, and the drawn icon stands where a goal has a picture.
 */
@Composable
@ReadOnlyComposable
fun Wallet.displayName(): String = shownName(LocalDrawnIcons.current)

fun Wallet.shownName(drawnIcons: Boolean): String = if (isGoal) goalName(name, drawnIcons) else name

/** The same for what only knows that [stored] is the name of a goal. */
internal fun goalName(stored: String, drawnIcons: Boolean): String = if (drawnIcons) GoalLabel.of(stored).name else stored

/** The same for a view model and for notifications. */
val Wallet.nameText: UiText get() = if (isGoal) UiText.GoalName(name) else UiText.Plain(name)

/** The category of a transaction, or all that it belongs to: "Groceries, Household". */
@Composable
fun categoryNames(row: TransactionWithCategory): String {
    val transaction = row.transaction
    if (!transaction.isSplit) return categoryDisplayName(transaction.categoryId, row.category?.name)
    return transaction.parts.mapIndexed { index, part -> categoryDisplayName(part.categoryId, row.partCategories.getOrNull(index)?.name) }
        .distinct().joinToString(stringResource(R.string.list_separator))
}

/**
 * The main line for a transaction in a list: what the user wrote, or what kind of
 * transaction it is when they wrote nothing.
 */
@Composable
fun transactionTitle(row: TransactionWithCategory): String {
    val transaction = row.transaction
    val description = transaction.userDescription
    return when {
        description.isEmpty() && transaction.isTransferFee -> stringResource(R.string.fee_title)
        description.isEmpty() -> categoryNames(row)
        transaction.categoryId == SystemCategories.SETTLEMENT ->
            stringResource(R.string.transaction_settlement_of, description)
        else -> description
    }
}
