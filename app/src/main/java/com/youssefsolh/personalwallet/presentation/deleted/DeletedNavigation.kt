package com.youssefsolh.personalwallet.presentation.deleted

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The transactions that were deleted in the last days. */
@Serializable
data object DeletedRoute

fun NavGraphBuilder.deletedScreens(navController: NavHostController) {
    composable<DeletedRoute> { entry ->
        DeletedScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
}
