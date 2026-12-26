package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ask.AskRoute
import com.youssefsolh.personalwallet.presentation.deleted.DeletedRoute
import com.youssefsolh.personalwallet.presentation.exporting.ExportRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import com.youssefsolh.personalwallet.presentation.navigation.Panes
import com.youssefsolh.personalwallet.presentation.navigation.TransactionsRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.navigation.hasTwoPanes
import com.youssefsolh.personalwallet.presentation.navigation.listPage
import com.youssefsolh.personalwallet.presentation.navigation.openTab
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetRoute
import kotlinx.serialization.Serializable

/** The transactions behind a number: those of a type, a category and a stretch of time, as far as they are given. */
@Serializable
data class TransactionListRoute(
    /** Name of the type. */
    val type: String? = null,
    val categoryId: String? = null,
    /** Only what was booked on the category itself, not on the ones below it. */
    val withoutSubcategories: Boolean = false,
    /** The first and the last moment. */
    val start: Long? = null,
    val end: Long? = null,
    /** Without debts and corrections: a number comes from a report or a budget, and both count the same. */
    val onlyInReports: Boolean = true,
    /** The budget these were spent from. The list is its page, with a way to its form. */
    val budgetId: String? = null,
    val tag: String? = null,
    val debitCardId: String? = null,
    val walletId: String? = null,
    /** Words in the description, see [ListFilters.words]. */
    val words: String? = null
) {
    internal fun toFilters() = ListFilters(
        type = type?.let { TransactionType.valueOf(it) },
        period = if (start != null && end != null) TransactionPeriod.CUSTOM else TransactionPeriod.ALL,
        days = if (start != null && end != null) ReportBuckets.Range(start, end) else null,
        categoryId = categoryId,
        withoutSubcategories = withoutSubcategories,
        tag = tag,
        debitCardId = debitCardId,
        walletId = walletId,
        words = words,
        onlyInReports = onlyInReports
    )
}

/** What a budget has been spent on. That is where a tap on a budget leads, wherever it is shown. */
fun transactionsOf(status: BudgetStatus) = TransactionListRoute(
    type = TransactionType.EXPENSE.name,
    categoryId = status.budget.categoryId.takeUnless { status.budget.isForAllSpending },
    start = status.start,
    end = status.end,
    budgetId = status.budget.id
)

/** One transaction beside its list. In a narrow window its details open over the list, without a page of their own. */
@Serializable
data class TransactionDetailsRoute(val id: String)

/** Wallets whose balance is not what their history adds up to. */
@Serializable
data object BalanceCheckRoute

/** Home, the list of all transactions, and what opens from them. */
internal fun NavGraphBuilder.homeScreens(navController: NavHostController, panes: Panes) {
    composable<HomeRoute> { entry ->
        HomeScreen(
            onOpen = navController.opener(entry),
            onOpenTab = { tab -> navController.from(entry) { openTab(tab) } },
            onEdit = navController.editor(entry),
            onRepeat = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
            onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
        )
    }

    listPage<TransactionsRoute>(panes, navController) { entry ->
        TransactionsScreen(
            onAdd = { navController.from(entry) { navigate(AddTransactionRoute()) } },
            onOpenDeleted = { navController.from(entry) { navigate(DeletedRoute) } },
            onExport = { navController.from(entry) { navigate(ExportRoute) } },
            onAsk = { text -> navController.from(entry) { navigate(AskRoute(text)) } },
            onEdit = { walletId, id -> navController.from(entry) { navigate(EditTransactionRoute(walletId, id)) } },
            onOpenDetails = { id: String -> navController.from(entry) { navigate(TransactionDetailsRoute(id)) } }.takeIf { hasTwoPanes() },
            onRepeat = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
            onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
        )
    }

    // What a budget was spent on opens beside the Planning tab, and is a list with details of its own elsewhere
    listPage<TransactionListRoute>(panes, navController, onlyAlone = true) { entry ->
        val route = entry.toRoute<TransactionListRoute>()
        TransactionsScreen(
            initial = route.toFilters(),
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEditBudget = route.budgetId?.let { id -> { navController.from(entry) { navigate(EditBudgetRoute(id)) } } },
            onEdit = { walletId, id -> navController.from(entry) { navigate(EditTransactionRoute(walletId, id)) } },
            onOpenDetails = { id: String -> navController.from(entry) { navigate(TransactionDetailsRoute(id)) } }.takeIf { hasTwoPanes() },
            onRepeat = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
            onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
        )
    }

    composable<TransactionDetailsRoute> { entry ->
        TransactionDetailsPage(
            id = entry.toRoute<TransactionDetailsRoute>().id,
            // The list it was opened from says that something was deleted, and offers to undo it
            list = remember(entry) { navController.previousBackStackEntry } ?: entry,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEdit = navController.editor(entry),
            onRepeat = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
            onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
        )
    }

    composable<BalanceCheckRoute> { entry ->
        BalanceCheckScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
}

private fun NavHostController.opener(entry: NavBackStackEntry): (Any) -> Unit =
    { route -> from(entry) { navigate(route) } }

private fun NavHostController.editor(entry: NavBackStackEntry): (String, String) -> Unit =
    { walletId, transactionId -> from(entry) { navigate(EditTransactionRoute(walletId, transactionId)) } }
