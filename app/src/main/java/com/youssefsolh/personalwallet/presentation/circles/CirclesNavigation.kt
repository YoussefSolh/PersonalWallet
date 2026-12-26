package com.youssefsolh.personalwallet.presentation.circles

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddCurrencyRoute
import com.youssefsolh.personalwallet.presentation.navigation.NEW_CURRENCY
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The list of savings circles. */
@Serializable
data object CirclesRoute

@Serializable
data class CircleRoute(val circleId: String)

@Serializable
data object AddCircleRoute

@Serializable
data class EditCircleRoute(val circleId: String)

/** The form for the user's own money. [money] is the name of a [CircleMoney]. */
@Serializable
data class CirclePaymentRoute(val circleId: String, val money: String, val round: Int)

/** Every screen of the savings circles. */
fun NavGraphBuilder.circles(navController: NavHostController) {
    composable<CirclesRoute> { entry ->
        CirclesScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAdd = { navController.from(entry) { navigate(AddCircleRoute) } },
            onOpen = { id -> navController.from(entry) { navigate(CircleRoute(id)) } }
        )
    }

    composable<CircleRoute> { entry ->
        val id = entry.toRoute<CircleRoute>().circleId
        CircleScreen(
            circleId = id,
            navigation = CircleNavigation(
                onBack = { navController.from(entry) { popBackStack() } },
                onEdit = { navController.from(entry) { navigate(EditCircleRoute(id)) } },
                onMoney = { money, round -> navController.from(entry) { navigate(CirclePaymentRoute(id, money.name, round)) } }
            )
        )
    }

    composable<AddCircleRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        CircleFormScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null },
            onSaved = { id ->
                navController.from(entry) { navigate(CircleRoute(id)) { popUpTo<AddCircleRoute> { inclusive = true } } }
            }
        )
    }

    composable<EditCircleRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        CircleFormScreen(
            circleId = entry.toRoute<EditCircleRoute>().circleId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null },
            onSaved = { navController.from(entry) { popBackStack() } }
        )
    }

    composable<CirclePaymentRoute> { entry ->
        val route = entry.toRoute<CirclePaymentRoute>()
        CirclePaymentScreen(
            circleId = route.circleId,
            money = CircleMoney.valueOf(route.money),
            round = route.round,
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }
}
