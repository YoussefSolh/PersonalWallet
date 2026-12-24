package com.youssefsolh.personalwallet.presentation.start

import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The first screen of an app without data. */
@Serializable
data object FirstStartRoute

/** Restoring a backup into an app without data. */
@Serializable
data object RestoreRoute

/** Whether this is one of the screens that an app with data never shows. */
internal val NavDestination.isBeforeHome: Boolean get() = hasRoute<FirstStartRoute>() || hasRoute<RestoreRoute>()

/** What comes before Home in an app without data. [onReady] opens Home. */
fun NavGraphBuilder.startScreens(navController: NavHostController, onReady: () -> Unit) {
    composable<FirstStartRoute> { entry ->
        FirstStartScreen(
            onStarted = onReady,
            onHaveBackup = { navController.from(entry) { navigate(RestoreRoute) } }
        )
    }

    composable<RestoreRoute> { entry ->
        RestoreScreen(
            hasData = false,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onRestored = onReady
        )
    }
}
