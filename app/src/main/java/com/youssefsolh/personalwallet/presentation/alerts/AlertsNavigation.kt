package com.youssefsolh.personalwallet.presentation.alerts

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Everything the app has to tell. */
@Serializable
data object AlertsRoute

/** The same after "Remind me tomorrow" was tapped in a notification that could not do it itself, because app lock is on. */
@Serializable
data object CardsLaterRoute

/** When and how the user is reminded of the bills of a card, or of all cards when it is null. */
@Serializable
data class CardPlanRoute(val cardId: String? = null)

/** The list behind the bell, and the reminders of credit cards. */
fun NavGraphBuilder.alertScreens(navController: NavHostController) {
    composable<AlertsRoute> { entry ->
        AlertsScreen(onNavigateBack = navController.back(entry), onOpen = navController.opener(entry))
    }

    composable<CardsLaterRoute> { entry ->
        AlertsScreen(onNavigateBack = navController.back(entry), onOpen = navController.opener(entry), putOffCards = true)
    }

    composable<CardPlanRoute> { entry ->
        CardPlanScreen(
            cardId = entry.toRoute<CardPlanRoute>().cardId,
            onNavigateBack = navController.back(entry),
            onOpen = navController.opener(entry)
        )
    }
}

private fun NavHostController.back(entry: NavBackStackEntry): () -> Unit = { from(entry) { popBackStack() } }

private fun NavHostController.opener(entry: NavBackStackEntry): (Any) -> Unit = { route -> from(entry) { navigate(route) } }
