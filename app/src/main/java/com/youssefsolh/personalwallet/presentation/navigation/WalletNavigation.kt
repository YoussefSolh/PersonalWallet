package com.youssefsolh.personalwallet.presentation.navigation

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.createGraph
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardRoute
import com.youssefsolh.personalwallet.presentation.accounts.accountScreens
import com.youssefsolh.personalwallet.presentation.alerts.CardRemindersLine
import com.youssefsolh.personalwallet.presentation.alerts.CardsLaterRoute
import com.youssefsolh.personalwallet.presentation.alerts.FirstDueDayQuestion
import com.youssefsolh.personalwallet.presentation.alerts.alertScreens
import com.youssefsolh.personalwallet.presentation.backup.backupScreens
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.cards.cardScreens
import com.youssefsolh.personalwallet.presentation.circles.circles
import com.youssefsolh.personalwallet.presentation.compare.CompareRoute
import com.youssefsolh.personalwallet.presentation.compare.compareScreens
import com.youssefsolh.personalwallet.presentation.deleted.DeletedRoute
import com.youssefsolh.personalwallet.presentation.deleted.deletedScreens
import com.youssefsolh.personalwallet.presentation.entry.AppShortcutsEffect
import com.youssefsolh.personalwallet.presentation.entry.SavedEntryMessage
import com.youssefsolh.personalwallet.presentation.entry.SavedEntryViewModel
import com.youssefsolh.personalwallet.presentation.entry.entryScreens
import com.youssefsolh.personalwallet.presentation.entry.openForm
import com.youssefsolh.personalwallet.presentation.exporting.ExportRoute
import com.youssefsolh.personalwallet.presentation.exporting.exportScreens
import com.youssefsolh.personalwallet.presentation.forecast.forecastScreens
import com.youssefsolh.personalwallet.presentation.goals.goals
import com.youssefsolh.personalwallet.presentation.guide.GuideHost
import com.youssefsolh.personalwallet.presentation.guide.GuideTargets
import com.youssefsolh.personalwallet.presentation.guide.GuideTips
import com.youssefsolh.personalwallet.presentation.guide.GuideTour
import com.youssefsolh.personalwallet.presentation.guide.GuideViewModel
import com.youssefsolh.personalwallet.presentation.guide.LocalGuideTargets
import com.youssefsolh.personalwallet.presentation.guide.LocalGuideTips
import com.youssefsolh.personalwallet.presentation.guide.manualScreens
import com.youssefsolh.personalwallet.presentation.help.helpScreens
import com.youssefsolh.personalwallet.domain.model.RecordOwner
import com.youssefsolh.personalwallet.presentation.circles.CircleRoute
import com.youssefsolh.personalwallet.presentation.home.LocalOpenOwner
import com.youssefsolh.personalwallet.presentation.home.PlanningTab
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsRoute
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.home.homeScreens
import com.youssefsolh.personalwallet.presentation.importing.ImportRoute
import com.youssefsolh.personalwallet.presentation.importing.importScreens
import com.youssefsolh.personalwallet.presentation.matching.matchScreens
import com.youssefsolh.personalwallet.presentation.left.LeftRoute
import com.youssefsolh.personalwallet.presentation.left.leftScreens
import com.youssefsolh.personalwallet.presentation.lockedcopy.backupLockScreens
import com.youssefsolh.personalwallet.presentation.ask.AskRoute
import com.youssefsolh.personalwallet.presentation.ask.askScreens
import com.youssefsolh.personalwallet.presentation.pdf.pdfScreens
import com.youssefsolh.personalwallet.presentation.year.YearRoute
import com.youssefsolh.personalwallet.presentation.year.yearScreens
import com.youssefsolh.personalwallet.presentation.people.people
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.presentation.planning.BillsLaterRoute
import com.youssefsolh.personalwallet.presentation.planning.RemindersRoute
import com.youssefsolh.personalwallet.presentation.loans.LoanRoute
import com.youssefsolh.personalwallet.presentation.loans.loanScreens
import com.youssefsolh.personalwallet.presentation.planning.planningScreens
import com.youssefsolh.personalwallet.presentation.shortfall.shortfallScreens
import com.youssefsolh.personalwallet.presentation.worth.worthScreens
import com.youssefsolh.personalwallet.presentation.start.FirstStartRoute
import com.youssefsolh.personalwallet.presentation.start.isBeforeHome
import com.youssefsolh.personalwallet.presentation.start.startScreens
import com.youssefsolh.personalwallet.presentation.subscriptions.subscriptionScreens
import com.youssefsolh.personalwallet.presentation.tags.LocalOpenTag
import com.youssefsolh.personalwallet.presentation.tags.TagsRoute
import com.youssefsolh.personalwallet.presentation.tags.tagScreens
import com.youssefsolh.personalwallet.presentation.tags.transactionsWith
import com.youssefsolh.personalwallet.presentation.ui.common.FixedPlaceLabel
import com.youssefsolh.personalwallet.presentation.ui.common.LocalFrameMessages
import com.youssefsolh.personalwallet.presentation.ui.common.OnEscape
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.PrivacyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailScreen

/** The tabs. Home is the root: Back from any other tab returns to it. */
/** The [chosenIcon] is the filled one: a filled icon says that something is chosen. */
enum class TopLevelTab(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val chosenIcon: Int
) {
    HOME(R.string.nav_home, R.drawable.symbol_home, R.drawable.symbol_home_filled),
    TRANSACTIONS(R.string.wallet_transactions, R.drawable.symbol_receipt_long, R.drawable.symbol_receipt_long_filled),
    REPORTS(R.string.nav_reports, R.drawable.symbol_pie_chart, R.drawable.symbol_pie_chart_filled),
    PLANNING(R.string.planning_title, R.drawable.symbol_edit_calendar, R.drawable.symbol_edit_calendar_filled)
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

/** Under this name a form finds the user's own currency that was added from it. */
internal const val NEW_CURRENCY = "new_currency"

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
        popUpTo<FirstStartRoute> { inclusive = true }
    }
}

private fun NavHostController.showFirstStart() {
    navigate(FirstStartRoute) {
        // Leave nothing of the deleted data on the back stack
        popUpTo(graph.id) { inclusive = true }
    }
    // Tabs left earlier were saved for later, and would come back with what they showed
    clearBackStack<TransactionsRoute>()
    clearBackStack<ReportsRoute>()
    clearBackStack<PlanningRoute>()
}

/**
 * Goes to the screen that a notification, a shortcut or the widget asked for, see [OpenRequests].
 * What is open stays below it, because it may be a form with something in it.
 */
internal fun NavHostController.openRequested(route: Any) {
    val top = currentBackStackEntry
    when {
        route is AddTransactionRoute -> openForm(route)

        route is ReceiptText -> {
            SharedReceipt.put(route.text)
            openForm(AddTransactionRoute(hasReceipt = true))
        }

        // There it is not enough to be on the page: opening it puts the reminders off
        route == BillsLaterRoute -> navigate(route) {
            if (top?.destination?.hasRoute<BillsLaterRoute>() == true) popUpTo<BillsLaterRoute> { inclusive = true }
        }

        route == CardsLaterRoute -> navigate(route) {
            if (top?.destination?.hasRoute<CardsLaterRoute>() == true) popUpTo<CardsLaterRoute> { inclusive = true }
        }

        // The details of a transaction have nothing in them that could be lost
        route == TransactionsRoute && (top?.destination?.hasRoute<TransactionDetailsRoute>() == true ||
            TopLevelTab.entries.any { top?.destination?.isTab(it) == true }) ->
            openTab(TopLevelTab.TRANSACTIONS)

        // Home is below everything. From one of the tabs it can be gone to, a form that is open stays
        route == HomeRoute -> if (TopLevelTab.entries.any { top?.destination?.isTab(it) == true }) openTab(TopLevelTab.HOME)

        else -> {
            // Going to the tab would close what is open, so there the list comes as a page of its own
            val page = if (route == TransactionsRoute) TransactionListRoute(onlyInReports = false) else route
            if (top?.shows(page) != true) navigate(page)
        }
    }
}

/** Whether this is that very page, and not only one of its kind: another bill gets a page of its own. */
private fun NavBackStackEntry.shows(page: Any): Boolean = when (page) {
    is BillRoute -> isAt(page)
    is PersonDebtRoute -> isAt(page)
    is TransactionListRoute -> isAt(page)
    is WalletDetailRoute -> isAt(page)
    is PayCardRoute -> isAt(page)
    else -> destination.hasRoute(page::class)
}

private inline fun <reified T : Any> NavBackStackEntry.isAt(page: T): Boolean =
    destination.hasRoute<T>() && toRoute<T>() == page

/** The app: the navigation graph inside [WalletAppScaffold]. With [needsSetUp] it begins on the first screen. */
@Composable
fun WalletApp(
    needsSetUp: Boolean,
    modifier: Modifier = Modifier,
    isFirstShow: () -> Boolean = { false },
    navController: NavHostController = rememberNavController()
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val panes = rememberPanes(navController)
    val isWide = hasTwoPanes()
    val list = remember(backStackEntry, isWide) { if (isWide) panes.findOpen() else null }
    // Also while something is open beside a tab, which then is still on the screen
    val tabDestination = (list ?: backStackEntry)?.destination
    val currentTab = TopLevelTab.entries.firstOrNull { tabDestination?.isTab(it) == true }

    EscapeGoesBack()

    val savedEntry: SavedEntryViewModel = hiltViewModel()
    val messages = remember { SnackbarHostState() }
    val guide: GuideViewModel = hiltViewModel()
    val guideTargets = remember { GuideTargets() }
    val openTips by guide.openTips.collectAsState()
    val guideProgress by guide.progress.collectAsState()
    val openTag: (String) -> Unit = { tag ->
        navController.currentBackStackEntry?.let { entry -> navController.from(entry) { navigate(transactionsWith(tag)) } }
    }
    val openOwner: (RecordOwner) -> Unit = { owner ->
        val route: Any = when (owner) {
            is RecordOwner.Loan -> LoanRoute(owner.id)
            is RecordOwner.Circle -> CircleRoute(owner.id)
        }
        navController.currentBackStackEntry?.let { entry -> navController.from(entry) { navigate(route) } }
    }
    CompositionLocalProvider(
        LocalFrameMessages provides messages,
        LocalOpenTag provides openTag,
        LocalOpenOwner provides openOwner,
        LocalPaneState provides remember(isWide) { PaneState(isWide) },
        LocalGuideTargets provides guideTargets,
        LocalGuideTips provides remember(openTips) { GuideTips(openTips, guide::onTipRead) }
    ) {
        WalletAppScaffold(
            currentTab = currentTab,
            onTabSelected = { navController.openTab(it) },
            modifier = modifier,
            snackbarHost = { SavedEntryMessage(savedEntry, messages, isAboveBar = currentTab != null && !isWindowWide()) }
        ) { contentModifier ->
            WalletNavHost(
                navController = navController,
                panes = panes,
                list = list,
                top = backStackEntry,
                needsSetUp = needsSetUp,
                onSetUp = guide::onSetUp,
                onShowTour = guide::start,
                onDataDeleted = {
                    savedEntry.forget()
                    guide.end()
                    navController.showFirstStart()
                },
                modifier = contentModifier
            )
        }
        GuideHost(guide, guideTargets, navController, currentDestination)
    }

    // When Android had closed the app in the background, the screens come back as they were,
    // though the app may have been set up, or all data deleted, since they were saved
    LaunchedEffect(Unit) {
        if (!isFirstShow()) return@LaunchedEffect
        val isBeforeHome = navController.currentDestination?.isBeforeHome ?: return@LaunchedEffect
        if (!needsSetUp && isBeforeHome) navController.showHome()
        if (needsSetUp && !isBeforeHome) navController.showFirstStart()
    }
    // While the app is being set up there is nothing to open yet
    val isSetUp = currentDestination?.isBeforeHome == false
    if (isSetUp) AppShortcutsEffect()
    if (isSetUp) FirstDueDayQuestion(mayAsk = guideProgress == null)
    // This runs only while the app is unlocked. The first screen is not there right away
    val request by OpenRequests.pending.collectAsState()
    val hasScreen = currentDestination != null
    LaunchedEffect(request, hasScreen) {
        if (request == null || !hasScreen) return@LaunchedEffect
        val route = OpenRequests.take() ?: return@LaunchedEffect
        if (navController.currentDestination?.isBeforeHome == false) navController.openRequested(route)
    }
    // The app leaves the screen while it is locked and gets a new controller afterwards. The
    // old one would go on listening to the activity
    DisposableEffect(navController) {
        onDispose { navController.setLifecycleOwner(NoLifecycle) }
    }
}

/** On Home there is nothing to go back to, and no key press closes the app. */
@Composable
internal fun EscapeGoesBack() {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    OnEscape { if (back?.hasEnabledCallbacks() == true) back.onBackPressed() }
}

private object NoLifecycle : LifecycleOwner {
    override val lifecycle: Lifecycle = LifecycleRegistry(this)
}

private val WIDE_WINDOW = 600.dp

/** Then the tabs are at the side. A bar below would take the little height a phone has when it is turned. */
@Composable
private fun isWindowWide(): Boolean = LocalWindowInfo.current.containerDpSize.width >= WIDE_WINDOW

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
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit
) {
    val isWide = isWindowWide()
    Scaffold(
        modifier = modifier,
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentTab != null && !isWide) {
                NavigationBar {
                    TopLevelTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == currentTab,
                            onClick = { onTabSelected(tab) },
                            icon = { Icon(painterResource(if (tab == currentTab) tab.chosenIcon else tab.icon), contentDescription = null) },
                            label = { FixedPlaceLabel(stringResource(tab.labelRes)) },
                            // Material's own choice hardly differs from the other labels
                            colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface)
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
                    icon = { Icon(painterResource(if (tab == currentTab) tab.chosenIcon else tab.icon), contentDescription = null) },
                    label = { FixedPlaceLabel(stringResource(tab.labelRes)) },
                    colors = NavigationRailItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface)
                )
            }
        }
    }
}

@Composable
private fun WalletNavHost(
    navController: NavHostController,
    panes: Panes,
    list: NavBackStackEntry?,
    top: NavBackStackEntry?,
    needsSetUp: Boolean,
    onSetUp: () -> Unit,
    onShowTour: (GuideTour) -> Unit,
    onDataDeleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Made here and not by NavHost, because the list beside it has to know the pages, too
    val graph = remember(navController, needsSetUp) {
        navController.walletGraph(panes, if (needsSetUp) FirstStartRoute else HomeRoute, onSetUp, onShowTour, onDataDeleted)
    }
    PanesRow(panes, list, top, modifier) {
        NavHost(
            navController = navController,
            graph = graph,
            enterTransition = { fadeIn(tween(SCREEN_CHANGE_MILLIS)) },
            exitTransition = { fadeOut(tween(SCREEN_CHANGE_MILLIS)) }
        )
    }
}

/** Every page of the app. Lists that have their details beside them in a wide window are a listPage. */
private fun NavHostController.walletGraph(
    panes: Panes,
    startDestination: Any,
    onSetUp: () -> Unit,
    onShowTour: (GuideTour) -> Unit,
    onDataDeleted: () -> Unit
): NavGraph {
    val navController = this
    panes.clear()
    return createGraph(startDestination = startDestination) {
        startScreens(
            navController,
            onReady = {
                onSetUp()
                navController.showHome()
            }
        )

        homeScreens(navController, panes)

        composable<ReportsRoute> { entry ->
            ReportsScreen(
                onOpenTransactions = { route -> navController.from(entry) { navigate(route) } },
                onOpenPdf = { route -> navController.from(entry) { navigate(route) } },
                onAsk = { navController.from(entry) { navigate(AskRoute()) } },
                onOpenYear = { moment -> navController.from(entry) { navigate(YearRoute(moment)) } }
            )
        }

        listPage<PlanningRoute>(panes, navController) { entry ->
            PlanningTab(onOpen = { route -> navController.from(entry) { navigate(route) } })
        }

        listPage<SettingsRoute>(panes, navController) { entry ->
            SettingsScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onNavigateToTags = { navController.from(entry) { navigate(TagsRoute) } },
                onNavigateToCategories = { navController.from(entry) { navigate(CategoriesRoute) } },
                onNavigateToCurrencies = { navController.from(entry) { navigate(CurrenciesRoute) } },
                onNavigateToLeft = { navController.from(entry) { navigate(LeftRoute) } },
                onNavigateToReminders = { navController.from(entry) { navigate(RemindersRoute) } },
                onNavigateToPrivacy = { navController.from(entry) { navigate(PrivacyRoute) } },
                onNavigateToAbout = { route -> navController.from(entry) { navigate(route) } },
                onNavigateToBackup = { navController.from(entry) { navigate(BackupRoute) } },
                onNavigateToImport = { navController.from(entry) { navigate(ImportRoute) } },
                onNavigateToDeleted = { navController.from(entry) { navigate(DeletedRoute) } },
                onNavigateToExport = { navController.from(entry) { navigate(ExportRoute) } },
                onDataDeleted = onDataDeleted
            )
        }

        importScreens(navController)
        exportScreens(navController)
        pdfScreens(navController)
        askScreens(navController)
        yearScreens(navController)

        backupScreens(navController)

        backupLockScreens(navController)

        planningScreens(navController)

        leftScreens(navController)

        forecastScreens(navController)

        loanScreens(navController)

        worthScreens(navController)

        shortfallScreens(navController)

        subscriptionScreens(navController)

        people(navController, panes)

        composable<PrivacyRoute> { entry ->
            PrivacyScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
        }

        manualScreens(navController, onShowTour)
        helpScreens(navController)

        composable<WalletDetailRoute> { entry ->
            val route: WalletDetailRoute = entry.toRoute()
            WalletDetailScreen(
                walletId = route.walletId,
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onNavigateToAddTransaction = { walletId -> navController.from(entry) { navigate(AddTransactionRoute(walletId)) } },
                onNavigateToTransfer = { walletId ->
                    navController.from(entry) { navigate(AddTransactionRoute(walletId, type = TransactionType.TRANSFER.name)) }
                },
                onNavigateToEditWallet = { walletId -> navController.from(entry) { navigate(EditWalletRoute(walletId)) } },
                onNavigateToCompare = { walletId -> navController.from(entry) { navigate(CompareRoute(walletId)) } },
                onNavigateToEditTransaction = { walletId, transactionId ->
                    navController.from(entry) { navigate(EditTransactionRoute(walletId, transactionId)) }
                },
                onRepeatTransaction = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
                onNavigateToDebts = { navController.from(entry) { navigate(DebtsRoute) } },
                onPayCard = { cardId -> navController.from(entry) { navigate(PayCardRoute(cardId)) } },
                cardReminders = { CardRemindersLine(route.walletId, onOpen = { page -> navController.from(entry) { navigate(page) } }) },
                onOpenRule = { ruleId -> navController.from(entry) { navigate(EditRecurringRoute(ruleId)) } },
                onOpen = { route -> navController.from(entry) { navigate(route) } }
            )
        }

        composable<AddWalletRoute> { entry ->
            val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
            AddWalletScreen(
                onNavigateBack = { navController.from(entry) { popBackStack() } },
                onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
                newCurrencyCode = newCurrencyCode,
                onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null },
                // The form gives way to the other one
                onAddDebitCard = { insteadOf ->
                    navController.from(entry) { navigate(DebitCardRoute(insteadOf = insteadOf)) { popUpTo<AddWalletRoute> { inclusive = true } } }
                }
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
                onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null },
                // The form gives way to the other one
                onAddDebitCard = { insteadOf ->
                    navController.from(entry) { navigate(DebitCardRoute(insteadOf = insteadOf)) { popUpTo<EditWalletRoute> { inclusive = true } } }
                }
            )
        }

        compareScreens(navController)
        matchScreens(navController)

        deletedScreens(navController)
        tagScreens(navController)

        entryScreens(navController)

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
        circles(navController)

        cardScreens(navController)
        accountScreens(navController)
        alertScreens(navController)
    }
}
