package com.youssefsolh.personalwallet.presentation.cards

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Pays what is owed on a credit card, from one of the wallets. */
@Serializable
data class PayCardRoute(
    val cardId: String,
    /** The day on which the bill was made that this is about. Once the payment is saved, nobody is reminded of that one again. */
    val closingDay: Long? = null
) {
    companion object {
        /** Both as one text, for a notification. */
        fun idOf(bill: Reminder.CardBill): String = "${bill.card.id}/${bill.closingDay}"

        fun fromId(id: String): PayCardRoute = PayCardRoute(id.substringBeforeLast('/'), id.substringAfterLast('/').toLongOrNull())
    }
}

/** What credit cards have beyond the page of a wallet. */
fun NavGraphBuilder.cardScreens(navController: NavHostController) {
    composable<PayCardRoute> { entry ->
        val route = entry.toRoute<PayCardRoute>()
        PayCardScreen(
            cardId = route.cardId,
            closingDay = route.closingDay,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddWallet = { navController.from(entry) { navigate(AddWalletRoute) } }
        )
    }
}
