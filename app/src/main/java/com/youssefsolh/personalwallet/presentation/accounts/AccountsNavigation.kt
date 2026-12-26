package com.youssefsolh.personalwallet.presentation.accounts

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.CardOfAccount
import com.youssefsolh.personalwallet.domain.util.ExpectedInterest
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** A debit card, or the form for a new one: of the account [walletId], or in place of the wallet [insteadOf]. */
@Serializable
data class DebitCardRoute(val cardId: String? = null, val walletId: String? = null, val insteadOf: String? = null)

/** The form for interest that a savings account should have got, filled in as far as the app can work it out. */
fun enterInterest(walletId: String, interest: ExpectedInterest) = AddTransactionRoute(
    walletId = walletId,
    type = TransactionType.INCOME.name,
    amount = interest.amount.toPlainString(),
    categoryId = DefaultCategories.INTEREST,
    day = interest.day,
    isInterest = true
)

/** Money that is only moved, from the account to the cash, with the card it was taken out with. */
private fun takeOutCash(card: DebitCard, cashWalletId: String?) = AddTransactionRoute(
    walletId = card.walletId, type = TransactionType.TRANSFER.name, toWalletId = cashWalletId, debitCardId = card.id
)

/** What makes up the number of a card: its expenses of the month. */
private fun transactionsOf(month: CardOfAccount) = TransactionListRoute(
    type = TransactionType.EXPENSE.name, start = month.month.start, end = month.month.end, debitCardId = month.card.id
)

fun NavGraphBuilder.accountScreens(navController: NavHostController) {
    composable<DebitCardRoute> { entry ->
        val route: DebitCardRoute = entry.toRoute()
        DebitCardScreen(
            cardId = route.cardId,
            walletId = route.walletId,
            insteadOf = route.insteadOf,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddAccount = { navController.from(entry) { navigate(AddWalletRoute) } },
            onOpenMonth = { month -> navController.from(entry) { navigate(transactionsOf(month)) } },
            onTakeOutCash = { month, cashWalletId ->
                navController.from(entry) { navigate(takeOutCash(month.card, cashWalletId)) }
            }
        )
    }
}
