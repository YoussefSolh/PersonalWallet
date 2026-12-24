package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddCurrencyRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.NEW_CURRENCY
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The list of savings goals. */
@Serializable
data object GoalsRoute

@Serializable
data class GoalRoute(val goalId: String)

@Serializable
data object AddGoalRoute

@Serializable
data class EditGoalRoute(val goalId: String)

@Serializable
data class PutAsideRoute(val goalId: String)

@Serializable
data class TakeOutRoute(val goalId: String)

/** Sets up a recurring transfer into the goal. */
@Serializable
data class RegularTransferRoute(val goalId: String)

/** Every screen of the savings goals. */
fun NavGraphBuilder.goals(navController: NavHostController) {
    composable<GoalsRoute> { entry ->
        GoalsScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddGoal = { navController.from(entry) { navigate(AddGoalRoute) } },
            onOpenGoal = { goalId -> navController.from(entry) { navigate(GoalRoute(goalId)) } }
        )
    }

    composable<GoalRoute> { entry ->
        val goalId = entry.toRoute<GoalRoute>().goalId
        GoalScreen(
            goalId = goalId,
            navigation = GoalNavigation(
                onBack = { navController.from(entry) { popBackStack() } },
                onEdit = { navController.from(entry) { navigate(EditGoalRoute(goalId)) } },
                onPutAside = { navController.from(entry) { navigate(PutAsideRoute(goalId)) } },
                onTakeOut = { navController.from(entry) { navigate(TakeOutRoute(goalId)) } },
                onAddRegularTransfer = { navController.from(entry) { navigate(RegularTransferRoute(goalId)) } },
                onOpenRegularTransfer = { ruleId -> navController.from(entry) { navigate(EditRecurringRoute(ruleId)) } },
                onEditTransaction = { walletId, transactionId ->
                    navController.from(entry) { navigate(EditTransactionRoute(walletId, transactionId)) }
                },
                onRepeatTransaction = { id -> navController.from(entry) { navigate(AddTransactionRoute(repeatId = id)) } },
                onOpenDebts = { navController.from(entry) { navigate(DebtsRoute) } }
            )
        )
    }

    composable<AddGoalRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        GoalFormScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null },
            // On to the new goal, where the first money can be put aside
            onSaved = { goalId ->
                navController.from(entry) { navigate(GoalRoute(goalId)) { popUpTo<AddGoalRoute> { inclusive = true } } }
            }
        )
    }

    composable<EditGoalRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        GoalFormScreen(
            goalId = entry.toRoute<EditGoalRoute>().goalId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null },
            onSaved = { navController.from(entry) { popBackStack() } }
        )
    }

    composable<PutAsideRoute> { entry ->
        GoalMoneyScreen(
            goalId = entry.toRoute<PutAsideRoute>().goalId,
            mode = GoalMoneyMode.PUT_ASIDE,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddWallet = { navController.from(entry) { navigate(AddWalletRoute) } }
        )
    }

    composable<TakeOutRoute> { entry ->
        GoalMoneyScreen(
            goalId = entry.toRoute<TakeOutRoute>().goalId,
            mode = GoalMoneyMode.TAKE_OUT,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddWallet = { navController.from(entry) { navigate(AddWalletRoute) } }
        )
    }

    composable<RegularTransferRoute> { entry ->
        GoalMoneyScreen(
            goalId = entry.toRoute<RegularTransferRoute>().goalId,
            mode = GoalMoneyMode.REGULARLY,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddWallet = { navController.from(entry) { navigate(AddWalletRoute) } }
        )
    }
}
