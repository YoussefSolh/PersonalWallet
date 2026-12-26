package com.youssefsolh.personalwallet.presentation.navigation

import kotlinx.serialization.Serializable

/**
 * Every screen's route. A route that needs arguments is a data class, so a screen
 * can't be opened without them and nothing is passed around as a formatted string.
 */

// The four tabs
@Serializable
data object HomeRoute

@Serializable
data object TransactionsRoute

@Serializable
data object ReportsRoute

@Serializable
data object PlanningRoute

@Serializable
data object SettingsRoute

@Serializable
data object DebtsRoute

@Serializable
data class WalletDetailRoute(val walletId: String)

@Serializable
data object AddWalletRoute

@Serializable
data class EditWalletRoute(val walletId: String)

@Serializable
data class AddTransactionRoute(
    /** The wallet to start with; null for the one used last. */
    val walletId: String? = null,
    /** Name of the type to start with. */
    val type: String? = null,
    /** An entry to repeat: the form starts as a copy of it, dated today. */
    val repeatId: String? = null,
    /**
     * What the bank has and the wallet has not, as plain text such as "12.50". The form starts with
     * this amount, and what is saved is ticked as found at the bank.
     */
    val foundAmount: String? = null,
    // What is known already of something the app suggests, see PreparedEntry
    val amount: String? = null,
    val categoryId: String? = null,
    val day: Long? = null,
    val toWalletId: String? = null,
    val debitCardId: String? = null,
    /** It is the interest of the wallet for the [day], which is settled once this is saved. */
    val isInterest: Boolean = false,
    /** The text of a receipt was shared with the app. It waits in SharedReceipt, so that it is kept nowhere. */
    val hasReceipt: Boolean = false
)

@Serializable
data class EditTransactionRoute(
    /** Empty for an expense that is in no wallet, which could not be a part of the route without a default. */
    val walletId: String = "",
    val transactionId: String
)

@Serializable
data object CategoriesRoute

@Serializable
data class AddCategoryRoute(
    /** Name of the type to start with, when the category is for a transaction. */
    val type: String? = null,
    /** The name to start with: what was searched for and not found. */
    val name: String? = null
)

@Serializable
data class EditCategoryRoute(val categoryId: String)

@Serializable
data object BackupRoute

@Serializable
data class AddPersonDebtRoute(
    /** The name to start with, when it is another debt with somebody. */
    val person: String? = null
)

@Serializable
data class PersonDebtRoute(val debtId: String)

@Serializable
data class EditPersonDebtRoute(val debtId: String)

@Serializable
data object PrivacyRoute

@Serializable
data object BudgetsRoute

@Serializable
data object RecurringRoute

@Serializable
data object AddRecurringRoute

@Serializable
data class EditRecurringRoute(val ruleId: String)

@Serializable
data object CurrenciesRoute

/** With [isOwn] it is for a currency that is not in the list of all: points, or an old currency. */
@Serializable
data class AddCurrencyRoute(val isOwn: Boolean = false)

@Serializable
data class EditCurrencyRoute(val currencyCode: String)
