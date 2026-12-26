package com.youssefsolh.personalwallet.presentation.ask

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Asking a question about one's own money. With a [text] from the search it is asked at once. */
@Serializable
data class AskRoute(val text: String = "")

internal fun NavGraphBuilder.askScreens(navController: NavHostController) {
    composable<AskRoute> { entry ->
        AskScreen(
            text = entry.toRoute<AskRoute>().text,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpen = { route -> navController.from(entry) { navigate(route) } }
        )
    }
}
