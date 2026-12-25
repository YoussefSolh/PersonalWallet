package com.youssefsolh.personalwallet.presentation.cards

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Pays what is owed on a credit card, from one of the wallets. */
@Serializable
data class PayCardRoute(val cardId: String)

/** What credit cards have beyond the page of a wallet. */
fun NavGraphBuilder.cardScreens(navController: NavHostController) {
    composable<PayCardRoute> { entry ->
        PayCardScreen(
            cardId = entry.toRoute<PayCardRoute>().cardId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddWallet = { navController.from(entry) { navigate(AddWalletRoute) } }
        )
    }
}
