package com.youssefsolh.personalwallet.presentation.tags

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** All tags, to rename and to delete them. */
@Serializable
data object TagsRoute

/** The page of a tag: all transactions that have it, also debts and corrections, and what they add up to. */
fun transactionsWith(tag: String) = TransactionListRoute(tag = tag, onlyInReports = false)

fun NavGraphBuilder.tagScreens(navController: NavHostController) {
    composable<TagsRoute> { entry ->
        TagsScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpenTag = { tag -> navController.from(entry) { navigate(transactionsWith(tag)) } }
        )
    }
}
