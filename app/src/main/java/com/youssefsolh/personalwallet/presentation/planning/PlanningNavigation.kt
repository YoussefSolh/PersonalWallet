package com.youssefsolh.personalwallet.presentation.planning

import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.alerts.CardPlanRoute
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.home.transactionsOf
import com.youssefsolh.personalwallet.presentation.navigation.AddRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.BudgetsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListScreen
import kotlinx.serialization.Serializable

/** The form for a budget: a new one, or the one with this id. */
@Serializable
data class EditBudgetRoute(val budgetId: String? = null)

/** A bill that is due, to add it or to skip it. */
@Serializable
data class BillRoute(val ruleId: String)

/** The bills after "Later" was tapped in a notification that could not do it itself, because app lock is on. */
@Serializable
data object BillsLaterRoute

@Serializable
data object RemindersRoute

/** Budgets, bills, recurring transactions and reminders. The Planning tab itself is one of the tabs in WalletNavigation. */
fun NavGraphBuilder.planningScreens(navController: NavHostController) {
    composable<BudgetsRoute> { entry ->
        BudgetsScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAdd = { navController.from(entry) { navigate(EditBudgetRoute()) } },
            onOpen = { status -> navController.from(entry) { navigate(transactionsOf(status)) } },
            onEdit = { budgetId -> navController.from(entry) { navigate(EditBudgetRoute(budgetId)) } }
        )
    }

    composable<EditBudgetRoute> { entry ->
        EditBudgetScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onDeleted = {
                navController.from(entry) {
                    popBackStack()
                    // What was spent from it is the page of the budget, which is gone
                    val below = currentBackStackEntry?.takeIf { it.destination.hasRoute<TransactionListRoute>() }
                    if (below?.toRoute<TransactionListRoute>()?.budgetId != null) popBackStack()
                }
            },
            budgetId = entry.toRoute<EditBudgetRoute>().budgetId
        )
    }

    composable<RecurringRoute> { entry ->
        RecurringListScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAdd = { navController.from(entry) { navigate(AddRecurringRoute) } },
            onEdit = { ruleId -> navController.from(entry) { navigate(EditRecurringRoute(ruleId)) } },
            onOpenBill = { ruleId -> navController.from(entry) { navigate(BillRoute(ruleId)) } }
        )
    }

    composable<BillsLaterRoute> { entry ->
        RecurringListScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAdd = { navController.from(entry) { navigate(AddRecurringRoute) } },
            onEdit = { ruleId -> navController.from(entry) { navigate(EditRecurringRoute(ruleId)) } },
            onOpenBill = { ruleId -> navController.from(entry) { navigate(BillRoute(ruleId)) } },
            putOffReminders = true
        )
    }

    composable<BillRoute> { entry ->
        BillScreen(
            ruleId = entry.toRoute<BillRoute>().ruleId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEdit = { ruleId -> navController.from(entry) { navigate(EditRecurringRoute(ruleId)) } }
        )
    }

    composable<AddRecurringRoute> { entry ->
        EditRecurringScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
    }

    composable<EditRecurringRoute> { entry ->
        EditRecurringScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            ruleId = entry.toRoute<EditRecurringRoute>().ruleId
        )
    }

    composable<RemindersRoute> { entry ->
        ReminderSettingsScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpenCards = { navController.from(entry) { navigate(CardPlanRoute()) } }
        )
    }
}
