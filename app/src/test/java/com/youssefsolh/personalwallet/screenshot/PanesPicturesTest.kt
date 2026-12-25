package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsPageContent
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsRoute
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsState
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.PanesForTests
import com.youssefsolh.personalwallet.presentation.navigation.PlanningRoute
import com.youssefsolh.personalwallet.presentation.navigation.SettingsRoute
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.navigation.TransactionsRoute
import com.youssefsolh.personalwallet.presentation.navigation.WalletAppScaffold
import com.youssefsolh.personalwallet.presentation.navigation.listPage
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsContent
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.robolectric.annotation.Config

/** Wide windows, with a list at the side and what was opened from it beside it. */
@Config(qualifiers = TABLET)
class PanesPicturesTest : ScreenPictures() {

    @Test
    fun transactions() = capture("panes_transactions") { Panes(TransactionsRoute, TransactionDetailsRoute(OPEN)) }

    @Test
    fun arabic() = captureArabic("panes_transactions") { Panes(TransactionsRoute, TransactionDetailsRoute(OPEN)) }

    @Test
    fun largeText() = captureLargeText("panes_transactions") { Panes(TransactionsRoute, TransactionDetailsRoute(OPEN)) }

    /** The narrowest window that has them. */
    @Test
    @Config(qualifiers = NARROWEST)
    fun narrowest() = draw("panes_narrowest_light", ThemeMode.LIGHT) { Panes(TransactionsRoute, AddTransactionRoute()) }

    @Test
    fun nothingOpen() = draw("panes_planning_light", ThemeMode.LIGHT) { Panes(PlanningRoute) }

    /** No tab, so there are no tabs at the side. */
    @Test
    fun settings() = draw("panes_settings_light", ThemeMode.LIGHT) { Panes(SettingsRoute) }

    @Composable
    private fun Panes(list: Any, details: Any? = null) {
        val navController = rememberNavController()
        PanesForTests(
            navController = navController,
            startDestination = list,
            pages = { panes ->
                listPage<TransactionsRoute>(panes, navController) {
                    TransactionsContent(
                        HomeSamples.transactionsTab, SearchActions(), TransactionActions(), onAdd = {}, onNavigateBack = null, onOpenDetails = {}
                    )
                }
                composable<TransactionDetailsRoute> {
                    TransactionDetailsPageContent(TransactionDetailsState(HomeSamples.listed(OPEN)), TransactionActions(), onNavigateBack = {})
                }
                composable<AddTransactionRoute> {
                    AddTransactionContent(EntrySampleData.typing, AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {})
                }
                listPage<PlanningRoute>(panes, navController) { PlanningContent(PlanningSampleData.planning, onOpen = {}) }
                listPage<SettingsRoute>(panes, navController) {
                    SettingsContent(SampleData.settings, lockAvailable = true, actions = SettingsActions())
                }
            }
        ) { shown, content ->
            val tab = when {
                shown?.destination?.hasRoute<TransactionsRoute>() == true -> TopLevelTab.TRANSACTIONS
                shown?.destination?.hasRoute<PlanningRoute>() == true -> TopLevelTab.PLANNING
                else -> null
            }
            WalletAppScaffold(currentTab = tab, onTabSelected = {}, content = content)
        }
        if (details != null) {
            LaunchedEffect(Unit) {
                // The pages are only there once the frame around them has been measured
                navController.currentBackStackEntryFlow.first()
                // As a tap on its line does
                val line = (details as? TransactionDetailsRoute)?.id
                navController.currentBackStackEntry?.savedStateHandle?.set("open_line", line)
                navController.navigate(details)
            }
        }
    }

    private companion object {
        const val OPEN = "saved"
    }
}

private const val TABLET = "w1280dp-h800dp-land-mdpi"
private const val NARROWEST = "w840dp-h700dp-land-mdpi"
