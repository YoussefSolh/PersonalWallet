package com.youssefsolh.personalwallet.presentation.people

import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddCurrencyRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddPersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditPersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.NEW_CURRENCY
import com.youssefsolh.personalwallet.presentation.navigation.Panes
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.navigation.listPage
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtScreen
import kotlinx.serialization.Serializable

/**
 * Everything between the user and one person. There is no record of a person, only a name that
 * stands in the debts, see [com.youssefsolh.personalwallet.domain.util.personKey].
 */
@Serializable
data class PersonRoute(val name: String = "")

/** The form for one payment that goes to the debts with a person, or that settles all of them. */
@Serializable
data class PersonPaymentRoute(val name: String = "", val settlesUp: Boolean = false)

/** The summary of the debts with a person, to be sent to them. */
@Serializable
data class StatementRoute(val name: String = "")

/** The debts: the list, the page of a person, a single debt, and what can be done with them. */
internal fun NavGraphBuilder.people(navController: NavHostController, panes: Panes) {
    listPage<DebtsRoute>(panes, navController) { entry ->
        DebtListScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAddDebt = { navController.from(entry) { navigate(AddPersonDebtRoute()) } },
            onOpenPerson = { name -> navController.from(entry) { navigate(PersonRoute(name)) } }
        )
    }

    composable<PersonRoute> { entry ->
        PersonScreen(
            name = entry.toRoute<PersonRoute>().name,
            navigation = PersonNavigation(
                onBack = { navController.from(entry) { popBackStack() } },
                onOpenDebt = { debtId -> navController.from(entry) { navigate(PersonDebtRoute(debtId)) } },
                onAddDebt = { name -> navController.from(entry) { navigate(AddPersonDebtRoute(name)) } },
                onPay = { name -> navController.from(entry) { navigate(PersonPaymentRoute(name)) } },
                onSettleUp = { name -> navController.from(entry) { navigate(PersonPaymentRoute(name, settlesUp = true)) } },
                onSendStatement = { name -> navController.from(entry) { navigate(StatementRoute(name)) } }
            )
        )
    }

    composable<PersonPaymentRoute> { entry ->
        val route = entry.toRoute<PersonPaymentRoute>()
        PersonPaymentScreen(
            name = route.name,
            settlesUp = route.settlesUp,
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }

    composable<StatementRoute> { entry ->
        StatementScreen(name = entry.toRoute<StatementRoute>().name, onNavigateBack = { navController.from(entry) { popBackStack() } })
    }

    composable<AddPersonDebtRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        EditPersonDebtScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            person = entry.toRoute<AddPersonDebtRoute>().person,
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null }
        )
    }

    composable<PersonDebtRoute> { entry ->
        PersonDebtScreen(
            debtId = entry.toRoute<PersonDebtRoute>().debtId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEdit = { debtId -> navController.from(entry) { navigate(EditPersonDebtRoute(debtId)) } },
            onOpenExpense = { id -> navController.from(entry) { navigate(EditTransactionRoute(transactionId = id)) } },
            onOpenPerson = { name ->
                // Back to the person when the debt was opened from there, instead of a second page on top
                navController.from(entry) { navigate(PersonRoute(name)) { popUpTo<PersonRoute> { inclusive = true } } }
            }
        )
    }

    composable<EditPersonDebtRoute> { entry ->
        EditPersonDebtScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            debtId = entry.toRoute<EditPersonDebtRoute>().debtId
        )
    }
}
