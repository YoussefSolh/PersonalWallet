package com.youssefsolh.personalwallet.presentation.year

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The look back at the year that [moment] is in. */
@Serializable
data class YearRoute(val moment: Long)

internal fun NavGraphBuilder.yearScreens(navController: NavHostController) {
    composable<YearRoute> { entry ->
        YearScreen(
            moment = entry.toRoute<YearRoute>().moment,
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }
}
