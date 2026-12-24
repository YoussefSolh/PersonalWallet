package com.youssefsolh.personalwallet.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.navigation.NavBackStackEntry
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
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.goals.goals
import com.youssefsolh.personalwallet.presentation.home.PlanningPlaceholder
import com.youssefsolh.personalwallet.presentation.home.homeScreens
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.CategoryListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.LoginScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.PrivacyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailScreen

/** The tabs. Home is the root: Back from any other tab returns to it. */
enum class TopLevelTab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Default.Home),
    TRANSACTIONS(R.string.wallet_transactions, Icons.AutoMirrored.Filled.ReceiptLong),
    REPORTS(R.string.nav_reports, Icons.Default.PieChart),
    PLANNING(R.string.nav_planning, Icons.Default.EditCalendar)
}

private fun NavDestination.isTab(tab: TopLevelTab): Boolean = when (tab) {
    TopLevelTab.HOME -> hasRoute<HomeRoute>()
    TopLevelTab.TRANSACTIONS -> hasRoute<TransactionsRoute>()
    TopLevelTab.REPORTS -> hasRoute<ReportsRoute>()
    TopLevelTab.PLANNING -> hasRoute<PlanningRoute>()
}

internal fun NavHostController.openTab(tab: TopLevelTab) {
    // Keep one copy of each tab, and bring its state back when it is opened again
    val options: NavOptionsBuilder.() -> Unit = {
        popUpTo<HomeRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    when (tab) {
        TopLevelTab.HOME -> navigate(HomeRoute, options)
        TopLevelTab.TRANSACTIONS -> navigate(TransactionsRoute, options)
        TopLevelTab.REPORTS -> navigate(ReportsRoute, options)
        TopLevelTab.PLANNING -> navigate(PlanningRoute, options)
    }
}

/** Under this name a transaction's form finds the category that was created from it. */
private const val NEW_CATEGORY = "new_category"

/** And under this one a form finds the user's own currency that was added from it. */
private const val NEW_CURRENCY = "new_currency"

/**
 * Goes on from the screen of [entry], but only while that is the current screen. A screen
 * that is sliding out still takes taps: a second tap on Back would close the screen below
 * it too, and a second tap on a row would open it twice.
 */
internal fun NavHostController.from(entry: NavBackStackEntry, go: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == entry.id) go()
}

private fun NavHostController.showHome() {
    navigate(HomeRoute) {
        popUpTo<LoginRoute> { inclusive = true }
    }
}

private fun NavHostController.showSignIn() {
    navigate(LoginRoute) {
        // Leave nothing of the signed-in session on the back stack
        popUpTo(graph.id) { inclusive = true }
    }
    // Tabs left earlier were saved for later; the next account must not get them back
    clearBackStack<TransactionsRoute>()
    clearBackStack<ReportsRoute>()
    clearBackStack<PlanningRoute>()
}

/** Goes to the screen that a notification, a shortcut or the widget asked for, see [OpenRequests]. */
private fun NavHostController.openRequested(route: Any) = navigate(route) { launchSingleTop = true }

/** The signed-in app: the navigation graph inside [WalletAppScaffold]. */
@Composable
fun WalletApp(
    startSignedIn: Boolean,
    modifier: Modifier = Modifier,
    isFirstShow: () -> Boolean = { false },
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

    // When Android had closed the app in the background, the screens come back as they were,
    // though the session may have started or ended since they were saved
    LaunchedEffect(Unit) {
        if (!isFirstShow()) return@LaunchedEffect
        val onSignIn = navController.currentDestination?.hasRoute<LoginRoute>() ?: return@LaunchedEffect
        if (startSignedIn && onSignIn) navController.showHome()
        if (!startSignedIn && !onSignIn) navController.showSignIn()
    }
    // This runs only while the app is unlocked. The first screen is not there right away
    val request by OpenRequests.pending.collectAsState()
    val hasScreen = currentDestination != null
    LaunchedEffect(request, hasScreen) {
        if (request == null || !hasScreen) return@LaunchedEffect
        val route = OpenRequests.take() ?: return@LaunchedEffect
        // While the app is being set up there is nothing to open yet
        val isSetUp = navController.currentDestination?.hasRoute<LoginRoute>() == false
        if (isSetUp) navController.openRequested(route)
    }
    // The app leaves the screen while it is locked and gets a new controller afterwards. The
    // old one would go on listening to the activity
    DisposableEffect(navController) {
        onDispose { navController.setLifecycleOwner(NoLifecycle) }
    }
}

private object NoLifecycle : LifecycleOwner {
    override val lifecycle: Lifecycle = LifecycleRegistry(this)
}

/** From this width on, the tabs are at the side: a bar below would take the little height a phone has when it is turned. */
private val WIDE_WINDOW = 600.dp

/**
 * How long a screen fades into the next one. The library's default is 0.7 seconds. Android's
 * setting for removing animations goes for this one too, as for all of Compose.
 */
private const val SCREEN_CHANGE_MILLIS = 250

/**
 * The frame around every screen: the tabs, shown when [currentTab] is one of the four tab
 * screens and hidden on the screens opened from them. They are below the screen, or beside it
 * in a wide window.
 *
 * Each screen draws its own top bar and handles the status bar itself. This frame
 * only reserves room for the tabs, and tells the screens that room is taken so
 * they do not add the system navigation bar's space a second time.
 */
@Composable
fun WalletAppScaffold(
    currentTab: TopLevelTab?,
    onTabSelected: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit
) {
    val isWide = LocalWindowInfo.current.containerDpSize.width >= WIDE_WINDOW
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentTab != null && !isWide) {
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
        val hasRail = currentTab != null && isWide
        Row(
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                // On a phone held sideways the camera is at one side of the screen
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
            if (hasRail) TabRail(currentTab, onTabSelected)
            val besideRail = if (hasRail) WindowInsets.systemBars.only(WindowInsetsSides.Start) else WindowInsets(0, 0, 0, 0)
            content(
                Modifier
                    .weight(1f)
                    .consumeWindowInsets(besideRail)
            )
        }
    }
}

@Composable
private fun TabRail(currentTab: TopLevelTab?, onTabSelected: (TopLevelTab) -> Unit) {
    NavigationRail {
        // Large text can make it higher than a phone that is turned
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            TopLevelTab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = tab == currentTab,
                    onClick = { onTabSelected(tab) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.labelRes)) }
                )
            }
        }
    }
}

@Composable
private fun WalletNavHost(
    navController: NavHostController,
    startSignedIn: Boolean,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = if (startSignedIn) HomeRoute else LoginRoute,
        modifier = modifier,
        enterTransition = { fadeIn(tween(SCREEN_CHANGE_MILLIS)) },
        exitTransition = { fadeOut(tween(SCREEN_CHANGE_MILLIS)) }
    ) {
        composable<LoginRoute> { entry ->
            // The sign-in screen has no top bar, so it keeps clear of the system bars here
            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                LoginScreen(
                    onLoginSuccess = navController::showHome
                )
            }
        }

        homeScreens(navController)

        composable<ReportsRoute> { entry ->
            ReportsScreen(onOpenTransactions = { route -> navController.from(entry) { navigate(route) } })
        }

        composable<PlanningRoute> { entry ->
            PlanningPlaceholder(onOpen = { route -> navController.from(entry) { navigate(route) } })
        }

        composable<DebtsRoute> { entry ->
            DebtListScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onAddDebt = { navController.from(entry) { navigate(AddPersonDebtRoute) } },
                onOpenDebt = { debtId -> navController.from(entry) { navigate(PersonDebtRoute(debtId)) } }
            )
        }

        composable<SettingsRoute> { entry ->
            SettingsScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onNavigateToCategories = { navController.from(entry) { navigate(CategoriesRoute) } },
                onNavigateToCurrencies = { navController.from(entry) { navigate(CurrenciesRoute) } },
                onNavigateToPrivacy = { navController.from(entry) { navigate(PrivacyRoute) } },
                onNavigateToBackup = { navController.from(entry) { navigate(BackupRoute) } },
                onSignedOut = navController::showSignIn
            )
        }

        composable<BackupRoute> { entry ->
            BackupScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        composable<BudgetsRoute> { entry ->
            BudgetsScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        composable<RecurringRoute> { entry ->
            RecurringListScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onAdd = { navController.from(entry) { navigate(AddRecurringRoute) } },
                onEdit = { ruleId -> navController.from(entry) { navigate(EditRecurringRoute(ruleId)) } }
            )
        }

        composable<AddRecurringRoute> { entry ->
            EditRecurringScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        composable<EditRecurringRoute> { entry ->
            EditRecurringScreen(onNavigateBack = { navController.from(entry) { popBackStack() } }, ruleId = entry.toRoute<EditRecurringRoute>().ruleId)
        }

        composable<AddPersonDebtRoute> { entry ->
            val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
            EditPersonDebtScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
                newCurrencyCode = newCurrencyCode,
                onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null }
            )
        }

        composable<PersonDebtRoute> { entry ->
            PersonDebtScreen(
                debtId = entry.toRoute<PersonDebtRoute>().debtId,
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onEdit = { debtId -> navController.from(entry) { navigate(EditPersonDebtRoute(debtId)) } }
            )
        }

        composable<EditPersonDebtRoute> { entry ->
            EditPersonDebtScreen(onNavigateBack = { navController.from(entry) { popBackStack() } }, debtId = entry.toRoute<EditPersonDebtRoute>().debtId)
        }

        composable<PrivacyRoute> { entry ->
            PrivacyScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        composable<WalletDetailRoute> { entry ->
            val route: WalletDetailRoute = entry.toRoute()
            WalletDetailScreen(
                walletId = route.walletId,
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onNavigateToAddTransaction = { walletId -> navController.from(entry) { navigate(AddTransactionRoute(walletId)) } },
                onNavigateToTransfer = { walletId -> navController.from(entry) { navigate(TransferRoute(walletId)) } },
                onNavigateToEditWallet = { walletId -> navController.from(entry) { navigate(EditWalletRoute(walletId)) } },
                onNavigateToEditTransaction = { walletId, transactionId ->
                    navController.from(entry) { navigate(EditTransactionRoute(walletId, transactionId)) }
                },
                onRepeatTransaction = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
                onNavigateToDebts = { navController.from(entry) { navigate(DebtsRoute) } }
            )
        }

        composable<AddWalletRoute> { entry ->
            val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
            AddWalletScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
                newCurrencyCode = newCurrencyCode,
                onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null }
            )
        }

        composable<EditWalletRoute> { entry ->
            val route: EditWalletRoute = entry.toRoute()
            val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
            AddWalletScreen(
                walletId = route.walletId,
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
                newCurrencyCode = newCurrencyCode,
                onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null }
            )
        }

        composable<AddTransactionRoute> { entry ->
            val route: AddTransactionRoute = entry.toRoute()
            val newCategoryId by entry.savedStateHandle.getStateFlow<String?>(NEW_CATEGORY, null).collectAsState()
            AddTransactionScreen(
                walletId = route.walletId.orEmpty(),
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                newCategoryId = newCategoryId,
                onNewCategoryUsed = { entry.savedStateHandle[NEW_CATEGORY] = null },
                onNavigateToAddCategory = { type -> navController.from(entry) { navigate(AddCategoryRoute(type.name)) } }
            )
        }

        composable<EditTransactionRoute> { entry ->
            val route: EditTransactionRoute = entry.toRoute()
            val newCategoryId by entry.savedStateHandle.getStateFlow<String?>(NEW_CATEGORY, null).collectAsState()
            AddTransactionScreen(
                walletId = route.walletId,
                transactionId = route.transactionId,
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                newCategoryId = newCategoryId,
                onNewCategoryUsed = { entry.savedStateHandle[NEW_CATEGORY] = null },
                onNavigateToAddCategory = { type -> navController.from(entry) { navigate(AddCategoryRoute(type.name)) } }
            )
        }

        composable<TransferRoute> { entry ->
            val route: TransferRoute = entry.toRoute()
            TransferScreen(fromWalletId = route.fromWalletId, onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        composable<CategoriesRoute> { entry ->
            CategoryListScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onNavigateToAddCategory = { navController.from(entry) { navigate(AddCategoryRoute()) } },
                onNavigateToEditCategory = { categoryId -> navController.from(entry) { navigate(EditCategoryRoute(categoryId)) } }
            )
        }

        composable<AddCategoryRoute> { entry ->
            val route: AddCategoryRoute = entry.toRoute()
            AddCategoryScreen(
                initialType = route.type?.let { TransactionType.valueOf(it) },
                onCreated = { id, type ->
                    // Opened from a transaction: choose the new category there, unless it is of another type
                    if (type.name == route.type) navController.previousBackStackEntry?.savedStateHandle?.set(NEW_CATEGORY, id)
                },
                onNavigateBack = { navController.from(entry) { popBackStack() } }
            )
        }

        composable<EditCategoryRoute> { entry ->
            val route: EditCategoryRoute = entry.toRoute()
            AddCategoryScreen(categoryId = route.categoryId, onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        composable<CurrenciesRoute> { entry ->
            ManageCurrenciesScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onNavigateToAddCurrency = { navController.from(entry) { navigate(AddCurrencyRoute()) } },
                onNavigateToEditCurrency = { code -> navController.from(entry) { navigate(EditCurrencyRoute(code)) } }
            )
        }

        composable<AddCurrencyRoute> { entry ->
            val route: AddCurrencyRoute = entry.toRoute()
            AddCurrencyScreen(
                isOwn = route.isOwn,
                // Opened from a form: choose the new currency there
                onSaved = { code ->
                    if (route.isOwn) navController.previousBackStackEntry?.savedStateHandle?.set(NEW_CURRENCY, code)
                },
                onNavigateBack = { navController.from(entry) { popBackStack() } }
            )
        }

        composable<EditCurrencyRoute> { entry ->
            val route: EditCurrencyRoute = entry.toRoute()
            AddCurrencyScreen(currencyCode = route.currencyCode, onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        goals(navController)
    }
}
