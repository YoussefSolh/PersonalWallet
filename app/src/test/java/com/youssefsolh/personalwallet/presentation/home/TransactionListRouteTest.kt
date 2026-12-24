package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a number in a report or a budget hands over to the list of its transactions. */
@RunWith(RobolectricTestRunner::class)
class TransactionListRouteTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `everything arrives, and what is not given stays open`() {
        val arrived = mutableListOf<Any>()
        lateinit var navController: NavHostController
        rule.setContent {
            navController = rememberNavController()
            NavHost(navController, startDestination = HomeRoute) {
                composable<HomeRoute> { }
                composable<TransactionListRoute> { arrived += it.toRoute<TransactionListRoute>() }
                composable<AddTransactionRoute> { arrived += it.toRoute<AddTransactionRoute>() }
            }
        }

        val narrow = TransactionListRoute("EXPENSE", "expense_food", withoutSubcategories = true, start = 0L, end = 1_775_001_599_999L, budgetId = "b")
        for (route in listOf(narrow, TransactionListRoute(), AddTransactionRoute(), AddTransactionRoute(repeatId = "t1"))) {
            arrived.clear()
            rule.runOnIdle { navController.navigate(route) }
            rule.waitForIdle()
            // The screen that fades out may be drawn once more
            assertThat(arrived).contains(route)
        }
    }

    @Test
    fun `the list shows just what the number counts`() {
        assertThat(TransactionListRoute(TransactionType.EXPENSE.name, "food", start = 1L, end = 9L).toFilters()).isEqualTo(
            ListFilters(
                type = TransactionType.EXPENSE,
                period = TransactionPeriod.CUSTOM,
                days = ReportBuckets.Range(1L, 9L),
                categoryId = "food",
                onlyInReports = true
            )
        )
        // Without both ends there is no period
        assertThat(TransactionListRoute(start = 1L).toFilters()).isEqualTo(ListFilters(onlyInReports = true))
    }
}
