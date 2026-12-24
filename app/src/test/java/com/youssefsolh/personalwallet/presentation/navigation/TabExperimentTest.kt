package com.youssefsolh.personalwallet.presentation.navigation

import android.annotation.SuppressLint
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TabExperimentTest {
    @get:Rule
    val rule = createComposeRule()
    private lateinit var navigation: NavHostController
    private val out = StringBuilder()

    @SuppressLint("RestrictedApi")
    private fun step(name: String, go: NavHostController.() -> Unit) {
        rule.runOnIdle { navigation.go() }
        rule.waitForIdle()
        rule.runOnIdle {
            out.append(name).append(" -> ").append(
                navigation.currentBackStack.value.drop(1).joinToString { it.destination.route!!.substringAfterLast('.') + "#" + it.id.take(3) + (it.arguments?.getString("ruleId") ?: "") }
            ).append('\n')
        }
    }

    private fun start() = rule.setContent {
        navigation = rememberNavController()
        NavHost(navigation, startDestination = HomeRoute) {
            composable<HomeRoute> { Text("Home") }
            composable<TransactionsRoute> { Text("List") }
            composable<ReportsRoute> { Text("Reports") }
            composable<PlanningRoute> { Text("Planning") }
            composable<AddTransactionRoute> { Text("Form") }
            composable<BillRoute> { Text("Bill") }
        }
    }

    @Test
    fun a() {
        start()
        step("home, form") { navigate(AddTransactionRoute()) }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("back") { popBackStack() }
        step("tab home") { openTab(TopLevelTab.HOME) }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("tab home") { openTab(TopLevelTab.HOME) }
        error("\n" + out)
    }

    @Test
    fun b() {
        start()
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("form") { navigate(AddTransactionRoute()) }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("tab reports") { openTab(TopLevelTab.REPORTS) }
        step("tab home") { openTab(TopLevelTab.HOME) }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        error("\n" + out)
    }

    @Test
    fun c() {
        start()
        step("form") { navigate(AddTransactionRoute()) }
        step("list on top") { navigate(TransactionsRoute) { launchSingleTop = true } }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("tab home") { openTab(TopLevelTab.HOME) }
        step("tab reports") { openTab(TopLevelTab.REPORTS) }
        step("tab home") { openTab(TopLevelTab.HOME) }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        error("\n" + out)
    }

    @Test
    fun d() {
        start()
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("form") { navigate(AddTransactionRoute()) }
        step("list on top") { navigate(TransactionsRoute) { launchSingleTop = true } }
        step("tab home") { openTab(TopLevelTab.HOME) }
        step("tab list") { openTab(TopLevelTab.TRANSACTIONS) }
        step("back") { popBackStack() }
        step("back") { popBackStack() }
        step("bill a") { navigate(BillRoute("a")) { launchSingleTop = true } }
        step("bill b") { navigate(BillRoute("b")) { launchSingleTop = true } }
        error("\n" + out)
    }
}
