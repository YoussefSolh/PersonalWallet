package com.youssefsolh.personalwallet.presentation.left

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The page that explains what is left until pay day. */
@Serializable
data object LeftRoute

fun NavGraphBuilder.leftScreens(navController: NavHostController) {
    composable<LeftRoute> { entry ->
        LeftScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpen = { route -> navController.from(entry) { navigate(route) } }
        )
    }
}
