package com.youssefsolh.personalwallet.presentation.exporting

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.pdf.PdfRoute
import kotlinx.serialization.Serializable

/** Taking everything out of the app as tables. */
@Serializable
data object ExportRoute

fun NavGraphBuilder.exportScreens(navController: NavHostController) {
    composable<ExportRoute> { entry ->
        ExportScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpenPdf = { navController.from(entry) { navigate(PdfRoute()) } }
        )
    }
}
