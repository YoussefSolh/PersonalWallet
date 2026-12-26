package com.youssefsolh.personalwallet.presentation.navigation

import android.annotation.SuppressLint
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.presentation.planning.BillsLaterRoute
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A notification can be tapped at any moment, also while something is half filled in. */
@RunWith(RobolectricTestRunner::class)
class OpenRequestedTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var navigation: NavHostController

    @Before
    fun open() {
        rule.setContent {
            navigation = rememberNavController()
            NavHost(navigation, startDestination = HomeRoute) {
                composable<HomeRoute> { Text("Home") }
                composable<TransactionsRoute> { Text("Transactions") }
                composable<TransactionListRoute> { Text("List") }
                composable<AddTransactionRoute> { Text("Form") }
                composable<BillRoute> { Text("Bill") }
                composable<BillsLaterRoute> { Text("Bills") }
                composable<PersonDebtRoute> { Text("Debt") }
            }
        }
        rule.waitForIdle()
    }

    private fun go(action: NavHostController.() -> Unit) {
        rule.runOnIdle { navigation.action() }
        rule.waitForIdle()
    }

    /** What is open, from below, with the id of a bill. */
    @SuppressLint("RestrictedApi")
    private fun pages(): List<Any> = navigation.currentBackStack.value.mapNotNull { entry ->
        when {
            entry.destination.hasRoute<HomeRoute>() -> HomeRoute
            entry.destination.hasRoute<TransactionsRoute>() -> TransactionsRoute
            entry.destination.hasRoute<TransactionListRoute>() -> entry.toRoute<TransactionListRoute>()
            entry.destination.hasRoute<AddTransactionRoute>() -> entry.toRoute<AddTransactionRoute>()
            entry.destination.hasRoute<BillRoute>() -> entry.toRoute<BillRoute>()
            entry.destination.hasRoute<BillsLaterRoute>() -> BillsLaterRoute
            entry.destination.hasRoute<PersonDebtRoute>() -> entry.toRoute<PersonDebtRoute>()
            else -> null
        }
    }

    @Test
    fun `from a tab the list of transactions is the other tab`() {
        go { openRequested(TransactionsRoute) }
        assertThat(pages()).containsExactly(HomeRoute, TransactionsRoute).inOrder()
        go { openRequested(TransactionsRoute) }
        assertThat(pages()).containsExactly(HomeRoute, TransactionsRoute).inOrder()
    }

    @Test
    fun `over a form the list opens on top, and Back leads to the form`() {
        val list = TransactionListRoute(onlyInReports = false)
        go { navigate(AddTransactionRoute("cash")) }
        go { openRequested(TransactionsRoute) }
        assertThat(pages()).containsExactly(HomeRoute, AddTransactionRoute("cash"), list).inOrder()
        go { openRequested(TransactionsRoute) }
        assertThat(pages()).containsExactly(HomeRoute, AddTransactionRoute("cash"), list).inOrder()
        go { popBackStack() }
        assertThat(pages()).containsExactly(HomeRoute, AddTransactionRoute("cash")).inOrder()

        // The transactions behind a number are another list
        val behindNumber = TransactionListRoute(type = "EXPENSE")
        go { navigate(behindNumber) }
        go { openRequested(TransactionsRoute) }
        assertThat(pages()).containsExactly(HomeRoute, AddTransactionRoute("cash"), behindNumber, list).inOrder()
    }

    @Test
    fun `another bill gets a page of its own, the same one does not open twice`() {
        go { openRequested(BillRoute("rent")) }
        go { openRequested(BillRoute("rent")) }
        assertThat(pages()).containsExactly(HomeRoute, BillRoute("rent")).inOrder()
        go { openRequested(BillRoute("power")) }
        assertThat(pages()).containsExactly(HomeRoute, BillRoute("rent"), BillRoute("power")).inOrder()

        go { openRequested(PersonDebtRoute("1")) }
        go { openRequested(PersonDebtRoute("1")) }
        go { openRequested(PersonDebtRoute("2")) }
        assertThat(pages().takeLast(3)).containsExactly(BillRoute("power"), PersonDebtRoute("1"), PersonDebtRoute("2")).inOrder()
    }

    @Test
    fun `the text of a receipt opens the form, and is not kept with the page`() {
        go { openRequested(ReceiptText("TOTAL 12.50")) }
        assertThat(pages()).containsExactly(HomeRoute, AddTransactionRoute(hasReceipt = true)).inOrder()
        assertThat(SharedReceipt.take()).isEqualTo("TOTAL 12.50")
        assertThat(SharedReceipt.take()).isNull()
    }

    @Test
    fun `Later puts the reminders off each time it is tapped`() {
        go { navigate(PersonDebtRoute("1")) }
        go { openRequested(BillsLaterRoute) }
        val first = navigation.currentBackStackEntry!!.id
        go { openRequested(BillsLaterRoute) }
        // The page before has done its work: this is another one, in its place
        assertThat(navigation.currentBackStackEntry!!.id).isNotEqualTo(first)
        assertThat(pages()).containsExactly(HomeRoute, PersonDebtRoute("1"), BillsLaterRoute).inOrder()
    }
}
