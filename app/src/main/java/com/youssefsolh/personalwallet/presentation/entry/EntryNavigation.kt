package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.navigation.AddCategoryRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.CategoriesRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditCategoryRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.CategoryListScreen

/** Under this name a transaction's form finds the category that was created from it. */
private const val NEW_CATEGORY = "new_category"

/** The form of a transaction, and the categories. */
fun NavGraphBuilder.entryScreens(navController: NavHostController) {
    composable<AddTransactionRoute> { entry ->
        val route: AddTransactionRoute = entry.toRoute()
        TransactionForm(
            navController = navController,
            entry = entry,
            walletId = route.walletId,
            type = route.type?.let { TransactionType.valueOf(it) },
            repeatId = route.repeatId,
            foundAmount = route.foundAmount,
            prepared = PreparedEntry.of(route)
        )
    }

    composable<EditTransactionRoute> { entry ->
        TransactionForm(navController = navController, entry = entry, transactionId = entry.toRoute<EditTransactionRoute>().transactionId)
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
            initialName = route.name.orEmpty(),
            onCreated = { id, type ->
                // Opened from a transaction: choose the new category there, unless it is of another type
                if (type.name == route.type) navController.previousBackStackEntry?.savedStateHandle?.set(NEW_CATEGORY, id)
            },
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }

    composable<EditCategoryRoute> { entry ->
        AddCategoryScreen(
            categoryId = entry.toRoute<EditCategoryRoute>().categoryId,
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }
}

@Composable
private fun TransactionForm(
    navController: NavHostController,
    entry: NavBackStackEntry,
    walletId: String? = null,
    type: TransactionType? = null,
    repeatId: String? = null,
    transactionId: String? = null,
    foundAmount: String? = null,
    prepared: PreparedEntry? = null
) {
    val newCategoryId by entry.savedStateHandle.getStateFlow<String?>(NEW_CATEGORY, null).collectAsState()
    AddTransactionScreen(
        walletId = walletId,
        type = type,
        repeatId = repeatId,
        transactionId = transactionId,
        foundAmount = foundAmount,
        prepared = prepared,
        onNavigateBack = { navController.from(entry) { popBackStack() } },
        onNavigateToAddCategory = { ofType, name -> navController.from(entry) { navigate(AddCategoryRoute(ofType.name, name)) } },
        onNavigateToAddWallet = { navController.from(entry) { navigate(AddWalletRoute) } },
        newCategoryId = newCategoryId,
        onNewCategoryUsed = { entry.savedStateHandle[NEW_CATEGORY] = null },
        onUntouchedChanged = entry::noteUntouched
    )
}

private const val UNTOUCHED = "untouched"

/** The form tells here whether anybody has filled something in yet. */
internal fun NavBackStackEntry.noteUntouched(isUntouched: Boolean) {
    savedStateHandle[UNTOUCHED] = isUntouched
}

/**
 * Opens the form for a new transaction from outside the app: from a shortcut, the widget or a
 * notification. A form that is open but still empty gives way to it, so that they do not pile up.
 * One with something in it stays below, and is there again after the new one is done.
 */
fun NavHostController.openForm(route: AddTransactionRoute) {
    val top = currentBackStackEntry
    val isEmptyForm = top?.destination?.hasRoute<AddTransactionRoute>() == true && top.savedStateHandle.get<Boolean>(UNTOUCHED) == true
    navigate(route) {
        if (isEmptyForm) popUpTo<AddTransactionRoute> { inclusive = true }
    }
}
