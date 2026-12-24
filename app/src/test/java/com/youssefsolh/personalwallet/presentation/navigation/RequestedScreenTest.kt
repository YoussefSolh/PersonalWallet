package com.youssefsolh.personalwallet.presentation.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.planning.BillsLaterRoute
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where a notification leads while the app shows a screen already. */
@RunWith(RobolectricTestRunner::class)
class RequestedScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var navigation: NavHostController

    @Before
    fun showHome() {
        rule.setContent {
            navigation = rememberNavController()
            NavHost(navigation, startDestination = HomeRoute) {
                composable<HomeRoute> { Text("Home") }
                composable<DebtsRoute> { Text("Debts") }
                composable<PersonDebtRoute> { Text("Debt") }
                composable<BillsLaterRoute> { Text("Bills") }
            }
        }
    }

    /** The screen that is open after [route] was asked for. */
    private fun open(route: Any) = rule.runOnIdle {
        navigation.openRequested(route)
        navigation.currentBackStackEntry!!
    }

    @Test
    fun `the reminder of another debt shows that debt, on a screen of its own`() {
        val first = open(PersonDebtRoute("sam"))
        val second = open(PersonDebtRoute("eva"))
        assertThat(second.toRoute<PersonDebtRoute>().debtId).isEqualTo("eva")
        // What a screen shows belongs to its place on the back stack: in the same one it would still be the first debt
        assertThat(second.id).isNotEqualTo(first.id)

        rule.runOnIdle { navigation.popBackStack() }
        rule.runOnIdle { assertThat(navigation.currentDestination).isEqualTo(navigation.graph.findStartDestination()) }
    }

    @Test
    fun `Later puts the reminders off each time it is tapped`() {
        assertThat(open(BillsLaterRoute).id).isNotEqualTo(open(BillsLaterRoute).id)
    }

    @Test
    fun `any other screen stays below the one that was asked for`() {
        val debts = open(DebtsRoute)
        open(PersonDebtRoute("sam"))
        rule.runOnIdle { navigation.popBackStack() }
        rule.runOnIdle { assertThat(navigation.currentBackStackEntry?.id).isEqualTo(debts.id) }
    }
}
