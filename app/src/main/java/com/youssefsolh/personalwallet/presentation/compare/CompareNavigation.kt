package com.youssefsolh.personalwallet.presentation.compare

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.matching.MatchRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** A wallet next to the balance at the bank, or to the cash that was counted. */
@Serializable
data class CompareRoute(val walletId: String)

fun NavGraphBuilder.compareScreens(navController: NavHostController) {
    composable<CompareRoute> { entry ->
        val walletId = entry.toRoute<CompareRoute>().walletId
        CompareScreen(
            walletId = walletId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onMatchFile = { navController.from(entry) { navigate(MatchRoute(walletId)) } },
            onAddMissing = { type, amount ->
                navController.from(entry) { navigate(AddTransactionRoute(walletId, type.name, foundAmount = amount)) }
            },
            onEdit = { fromWalletId, transactionId ->
                navController.from(entry) { navigate(EditTransactionRoute(fromWalletId, transactionId)) }
            },
            onRepeat = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
            onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
        )
    }
}
