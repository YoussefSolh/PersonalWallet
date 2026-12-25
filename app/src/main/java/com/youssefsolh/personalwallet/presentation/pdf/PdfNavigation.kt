package com.youssefsolh.personalwallet.presentation.pdf

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import kotlinx.serialization.Serializable

/** Making a report as a PDF, at first for the period that is given: its first and its last moment, or else this month. */
@Serializable
data class PdfRoute(val period: String = ReportPeriod.MONTH.name, val start: Long? = null, val end: Long? = null) {
    constructor(period: ReportPeriod, start: Long, end: Long) : this(period.name, start, end)
}

fun NavGraphBuilder.pdfScreens(navController: NavHostController) {
    composable<PdfRoute> { entry ->
        PdfScreen(route = entry.toRoute(), onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
}
