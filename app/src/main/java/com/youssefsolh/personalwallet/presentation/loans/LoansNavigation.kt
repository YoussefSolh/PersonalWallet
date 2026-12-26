package com.youssefsolh.personalwallet.presentation.loans

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddCurrencyRoute
import com.youssefsolh.personalwallet.presentation.navigation.NEW_CURRENCY
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.worth.AddBelongingRoute
import kotlinx.serialization.Serializable

/** Opens the loans from a transaction that belongs to one. Null where nothing can be opened. */
val LocalOpenLoans = staticCompositionLocalOf<(() -> Unit)?> { null }

@Serializable
data object LoansRoute

@Serializable
data class LoanRoute(val loanId: String)

@Serializable
data object AddLoanRoute

@Serializable
data class EditLoanRoute(val loanId: String)

/** The payment that is due next, or one on top of the plan. */
@Serializable
data class PayLoanRoute(val loanId: String, val isExtra: Boolean = false)

/** Every screen of the loans. */
fun NavGraphBuilder.loanScreens(navController: NavHostController) {
    composable<LoansRoute> { entry ->
        LoansScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onAdd = { navController.from(entry) { navigate(AddLoanRoute) } },
            onOpen = { loanId -> navController.from(entry) { navigate(LoanRoute(loanId)) } }
        )
    }

    composable<LoanRoute> { entry ->
        val loanId = entry.toRoute<LoanRoute>().loanId
        LoanScreen(
            loanId = loanId,
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onEdit = { navController.from(entry) { navigate(EditLoanRoute(loanId)) } },
            onPay = { navController.from(entry) { navigate(PayLoanRoute(loanId)) } },
            onPayExtra = { navController.from(entry) { navigate(PayLoanRoute(loanId, isExtra = true)) } },
            onAddThing = { name, currency -> navController.from(entry) { navigate(AddBelongingRoute(name, currency)) } }
        )
    }

    composable<AddLoanRoute> { entry ->
        val newCurrencyCode by entry.savedStateHandle.getStateFlow<String?>(NEW_CURRENCY, null).collectAsState()
        LoanFormScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onSaved = { loanId -> navController.from(entry) { navigate(LoanRoute(loanId)) { popUpTo<AddLoanRoute> { inclusive = true } } } },
            onAddOwnCurrency = { navController.from(entry) { navigate(AddCurrencyRoute(isOwn = true)) } },
            newCurrencyCode = newCurrencyCode,
            onNewCurrencyUsed = { entry.savedStateHandle[NEW_CURRENCY] = null }
        )
    }

    composable<EditLoanRoute> { entry ->
        LoanFormScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onSaved = { navController.from(entry) { popBackStack() } },
            loanId = entry.toRoute<EditLoanRoute>().loanId
        )
    }

    composable<PayLoanRoute> { entry ->
        val route = entry.toRoute<PayLoanRoute>()
        LoanPaymentScreen(route.loanId, route.isExtra, onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
}

/**
 * The page of a recurring transaction, or what [ofLoan] shows when a loan asks for its payments with it. A loan has pages of
 * its own, because one payment is two transactions there. Whatever leads here, a list or a notification, finds the right one.
 */
@Composable
fun UnlessOfLoan(ruleId: String, ofLoan: @Composable (loanId: String) -> Unit, viewModel: LoanOfRuleViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val found by viewModel.loan.collectAsStateWithLifecycle()
    LaunchedEffect(ruleId) { viewModel.find(ruleId) }
    val loan = found ?: return
    if (loan.loanId == null) content() else ofLoan(loan.loanId)
}
