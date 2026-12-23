package com.youssefsolh.personalwallet.presentation.navigation

import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AllTransactionsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupScreen
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.CategoryListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.DashboardScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.LoginScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.PrivacyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailScreen

/** The tabs of the bottom bar. Home is the root: Back from any other tab returns to it. */
enum class TopLevelTab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Default.Home),
    REPORTS(R.string.nav_reports, Icons.Default.PieChart),
    DEBTS(R.string.nav_debts, Icons.Default.Handshake),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings)
}

private fun NavDestination.isTab(tab: TopLevelTab): Boolean = when (tab) {
    TopLevelTab.HOME -> hasRoute<DashboardRoute>()
    TopLevelTab.REPORTS -> hasRoute<ReportsRoute>()
    TopLevelTab.DEBTS -> hasRoute<DebtsRoute>()
    TopLevelTab.SETTINGS -> hasRoute<SettingsRoute>()
}

private fun NavHostController.openTab(tab: TopLevelTab) {
    // Keep one copy of each tab, and bring its state back when it is opened again
    val options: NavOptionsBuilder.() -> Unit = {
        popUpTo<DashboardRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    when (tab) {
        TopLevelTab.HOME -> navigate(DashboardRoute, options)
        TopLevelTab.REPORTS -> navigate(ReportsRoute, options)
        TopLevelTab.DEBTS -> navigate(DebtsRoute, options)
        TopLevelTab.SETTINGS -> navigate(SettingsRoute, options)
    }
}

/** The signed-in app: the navigation graph inside [WalletAppScaffold]. */
@Composable
fun WalletApp(
    startSignedIn: Boolean,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentTab = TopLevelTab.entries.firstOrNull { currentDestination?.isTab(it) == true }

    WalletAppScaffold(
        currentTab = currentTab,
        onTabSelected = { navController.openTab(it) },
        modifier = modifier
    ) { contentModifier ->
        WalletNavHost(
            navController = navController,
            startSignedIn = startSignedIn,
            modifier = contentModifier
        )
    }
}

/**
 * The frame around every screen: the bottom bar, shown when [currentTab] is one of the
 * four tab screens and hidden on the screens opened from them.
 *
 * Each screen draws its own top bar and handles the status bar itself. This frame
 * only reserves room for the bottom bar, and tells the screens that room is taken so
 * they do not add the system navigation bar's space a second time.
 */
@Composable
fun WalletAppScaffold(
    currentTab: TopLevelTab?,
    onTabSelected: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit
) {
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentTab != null) {
                NavigationBar {
                    TopLevelTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == currentTab,
                            onClick = { onTabSelected(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        content(
            Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        )
    }
}

@Composable
private fun WalletNavHost(
    navController: NavHostController,
    startSignedIn: Boolean,
    modifier: Modifier = Modifier
) {
    val back: () -> Unit = { navController.popBackStack() }

    NavHost(
        navController = navController,
        startDestination = if (startSignedIn) DashboardRoute else LoginRoute,
        modifier = modifier
    ) {
        composable<LoginRoute> {
            // The sign-in screen has no top bar, so it keeps clear of the system bars here
            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                LoginScreen(
                    onLoginSuccess = {
                        navController.navigate(DashboardRoute) {
                            popUpTo<LoginRoute> { inclusive = true }
                        }
                    }
                )
            }
        }

        composable<DashboardRoute> {
            DashboardScreen(
                onOpenWallet = { walletId -> navController.navigate(WalletDetailRoute(walletId)) },
                onAddWallet = { navController.navigate(AddWalletRoute) },
                onOpenTransactions = { navController.navigate(AllTransactionsRoute) }
            )
        }

        composable<ReportsRoute> {
            ReportsScreen()
        }

        composable<DebtsRoute> {
            DebtListScreen(
                onAddDebt = { navController.navigate(AddPersonDebtRoute) },
                onOpenDebt = { debtId -> navController.navigate(PersonDebtRoute(debtId)) }
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(
                onNavigateToCategories = { navController.navigate(CategoriesRoute) },
                onNavigateToCurrencies = { navController.navigate(CurrenciesRoute) },
                onNavigateToBudgets = { navController.navigate(BudgetsRoute) },
                onNavigateToRecurring = { navController.navigate(RecurringRoute) },
                onNavigateToPrivacy = { navController.navigate(PrivacyRoute) },
                onNavigateToBackup = { navController.navigate(BackupRoute) },
                onSignedOut = {
                    navController.navigate(LoginRoute) {
                        // Leave nothing of the signed-in session on the back stack
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                    // Tabs left earlier were saved for later; the next account must not get them back
                    navController.clearBackStack<ReportsRoute>()
                    navController.clearBackStack<DebtsRoute>()
                    navController.clearBackStack<SettingsRoute>()
                }
            )
        }

        composable<BackupRoute> {
            BackupScreen(onNavigateBack = back)
        }

        composable<AllTransactionsRoute> {
            AllTransactionsScreen(
                onNavigateBack = back,
                onOpenTransaction = { walletId, transactionId ->
                    navController.navigate(EditTransactionRoute(walletId, transactionId))
                }
            )
        }

        composable<BudgetsRoute> {
            BudgetsScreen(onNavigateBack = back)
        }

        composable<RecurringRoute> {
            RecurringListScreen(
                onNavigateBack = back,
                onAdd = { navController.navigate(AddRecurringRoute) },
                onEdit = { ruleId -> navController.navigate(EditRecurringRoute(ruleId)) }
            )
        }

        composable<AddRecurringRoute> {
            EditRecurringScreen(onNavigateBack = back)
        }

        composable<EditRecurringRoute> { entry ->
            EditRecurringScreen(onNavigateBack = back, ruleId = entry.toRoute<EditRecurringRoute>().ruleId)
        }

        composable<AddPersonDebtRoute> {
            EditPersonDebtScreen(onNavigateBack = back)
        }

        composable<PersonDebtRoute> { entry ->
            PersonDebtScreen(
                debtId = entry.toRoute<PersonDebtRoute>().debtId,
                onNavigateBack = back,
                onEdit = { debtId -> navController.navigate(EditPersonDebtRoute(debtId)) }
            )
        }

        composable<EditPersonDebtRoute> { entry ->
            EditPersonDebtScreen(onNavigateBack = back, debtId = entry.toRoute<EditPersonDebtRoute>().debtId)
        }

        composable<PrivacyRoute> {
            PrivacyScreen(onNavigateBack = back)
        }

        composable<WalletDetailRoute> { entry ->
            val route: WalletDetailRoute = entry.toRoute()
            WalletDetailScreen(
                walletId = route.walletId,
                onNavigateBack = back,
                onNavigateToAddTransaction = { walletId -> navController.navigate(AddTransactionRoute(walletId)) },
                onNavigateToTransfer = { walletId -> navController.navigate(TransferRoute(walletId)) },
                onNavigateToEditWallet = { walletId -> navController.navigate(EditWalletRoute(walletId)) },
                onNavigateToEditTransaction = { walletId, transactionId ->
                    navController.navigate(EditTransactionRoute(walletId, transactionId))
                }
            )
        }

        composable<AddWalletRoute> {
            AddWalletScreen(onNavigateBack = back)
        }

        composable<EditWalletRoute> { entry ->
            val route: EditWalletRoute = entry.toRoute()
            AddWalletScreen(walletId = route.walletId, onNavigateBack = back)
        }

        composable<AddTransactionRoute> { entry ->
            val route: AddTransactionRoute = entry.toRoute()
            AddTransactionScreen(
                walletId = route.walletId,
                onNavigateBack = back,
                onNavigateToAddCategory = { navController.navigate(AddCategoryRoute) }
            )
        }

        composable<EditTransactionRoute> { entry ->
            val route: EditTransactionRoute = entry.toRoute()
            AddTransactionScreen(
                walletId = route.walletId,
                transactionId = route.transactionId,
                onNavigateBack = back,
                onNavigateToAddCategory = { navController.navigate(AddCategoryRoute) }
            )
        }

        composable<TransferRoute> { entry ->
            val route: TransferRoute = entry.toRoute()
            TransferScreen(fromWalletId = route.fromWalletId, onNavigateBack = back)
        }

        composable<CategoriesRoute> {
            CategoryListScreen(
                onNavigateBack = back,
                onNavigateToAddCategory = { navController.navigate(AddCategoryRoute) },
                onNavigateToEditCategory = { categoryId -> navController.navigate(EditCategoryRoute(categoryId)) }
            )
        }

        composable<AddCategoryRoute> {
            AddCategoryScreen(onNavigateBack = back)
        }

        composable<EditCategoryRoute> { entry ->
            val route: EditCategoryRoute = entry.toRoute()
            AddCategoryScreen(categoryId = route.categoryId, onNavigateBack = back)
        }

        composable<CurrenciesRoute> {
            ManageCurrenciesScreen(
                onNavigateBack = back,
                onNavigateToAddCurrency = { navController.navigate(AddCurrencyRoute) },
                onNavigateToEditCurrency = { code -> navController.navigate(EditCurrencyRoute(code)) }
            )
        }

        composable<AddCurrencyRoute> {
            AddCurrencyScreen(onNavigateBack = back)
        }

        composable<EditCurrencyRoute> { entry ->
            val route: EditCurrencyRoute = entry.toRoute()
            AddCurrencyScreen(currencyCode = route.currencyCode, onNavigateBack = back)
        }
    }
}
