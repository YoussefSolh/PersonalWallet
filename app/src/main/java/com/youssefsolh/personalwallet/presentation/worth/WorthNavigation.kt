package com.youssefsolh.personalwallet.presentation.worth

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.domain.worth.WorthKind
import com.youssefsolh.personalwallet.presentation.circles.CircleRoute
import com.youssefsolh.personalwallet.presentation.goals.GoalRoute
import com.youssefsolh.personalwallet.presentation.loans.LoanRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddCurrencyRoute
import com.youssefsolh.personalwallet.presentation.navigation.NEW_CURRENCY
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** Everything the user has, less what is owed. */
@Serializable
data object WorthRoute

@Serializable
data class BelongingRoute(val belongingId: String)

/** With a [name] and a [currency] to start with, when it was bought with a loan. */
@Serializable
data class AddBelongingRoute(val name: String? = null, val currency: String? = null)

@Serializable
data class EditBelongingRoute(val belongingId: String)

fun NavGraphBuilder.worthScreens(navController: NavHostController) {
    composable<WorthRoute> { entry ->
        WorthScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAdd = { navController.from(entry) { navigate(AddBelongingRoute()) } },
            onOpen = { kind, id -> navController.from(entry) { navigate(routeOf(kind, id)) } }
        )
    }

    composable<BelongingRoute> { entry ->
        val id = entry.toRoute<BelongingRoute>().belongingId
        BelongingScreen(
            belongingId = id,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEdit = { navController.from(entry) { navigate(EditBelongingRoute(id)) } }
        )
    }

    composable<AddBelongingRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        val route = entry.toRoute<AddBelongingRoute>()
        BelongingFormScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            name = route.name,
            currency = route.currency,
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null }
        )
    }

    composable<EditBelongingRoute> { entry ->
        BelongingFormScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            belongingId = entry.toRoute<EditBelongingRoute>().belongingId
        )
    }
}

private fun routeOf(kind: WorthKind, id: String): Any = when (kind) {
    WorthKind.WALLET, WorthKind.CARD -> WalletDetailRoute(id)
    WorthKind.GOAL -> GoalRoute(id)
    WorthKind.BELONGING -> BelongingRoute(id)
    WorthKind.LENT, WorthKind.BORROWED -> PersonDebtRoute(id)
    WorthKind.LOAN -> LoanRoute(id)
    WorthKind.CIRCLE -> CircleRoute(id)
}
