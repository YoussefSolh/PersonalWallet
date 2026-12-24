package com.youssefsolh.personalwallet.presentation.importing

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Bringing in transactions from a file. */
@Serializable
data object ImportRoute

fun NavGraphBuilder.importScreens(navController: NavHostController) {
    composable<ImportRoute> { entry ->
        ImportScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
}
