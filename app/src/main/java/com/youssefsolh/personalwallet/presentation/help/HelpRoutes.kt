package com.youssefsolh.personalwallet.presentation.help

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

@Serializable
data object HelpRoute

@Serializable
data object WhatsNewRoute

@Serializable
data object OpenSourceRoute

/** The licences of one entry of the list of open-source software, or without an id the licence of the app itself. */
@Serializable
data class LicenseRoute(val softwareId: String? = null)

@Serializable
data object CrashReportRoute

/** Help and the other screens behind Settings > About. */
fun NavGraphBuilder.helpScreens(navController: NavHostController) {
    composable<HelpRoute> { entry ->
        HelpScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpenReport = { navController.from(entry) { navigate(CrashReportRoute) } }
        )
    }
    composable<WhatsNewRoute> { entry ->
        WhatsNewScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
    composable<OpenSourceRoute> { entry ->
        OpenSourceScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpenAppLicense = { navController.from(entry) { navigate(LicenseRoute()) } },
            onOpenSoftware = { id -> navController.from(entry) { navigate(LicenseRoute(id)) } }
        )
    }
    composable<LicenseRoute> { entry ->
        LicenseScreen(
            softwareId = entry.toRoute<LicenseRoute>().softwareId,
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }
    composable<CrashReportRoute> { entry ->
        CrashReportScreen(viewModel = hiltViewModel(), onClose = { navController.from(entry) { popBackStack() } })
    }
}
