package com.youssefsolh.personalwallet.presentation.matching

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** A wallet next to a statement of the bank. */
@Serializable
data class MatchRoute(val walletId: String)

fun NavGraphBuilder.matchScreens(navController: NavHostController) {
    composable<MatchRoute> { entry ->
        MatchScreen(
            walletId = entry.toRoute<MatchRoute>().walletId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEdit = { walletId, transactionId -> navController.from(entry) { navigate(EditTransactionRoute(walletId, transactionId)) } },
            onRepeat = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
            onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
        )
    }
}
