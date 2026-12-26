package com.youssefsolh.personalwallet.presentation.shortfall

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Where money runs short in the next weeks, and what leads to it. */
@Serializable
data object ShortfallsRoute

fun NavGraphBuilder.shortfallScreens(navController: NavHostController) {
    composable<ShortfallsRoute> { entry ->
        ShortfallsScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpen = { route -> navController.from(entry) { navigate(route) } }
        )
    }
}
