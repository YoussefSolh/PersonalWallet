package com.youssefsolh.personalwallet.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.createGraph

/** The panes put together as in WalletApp, with other pages in them. [frame] is what is around them. */
@Composable
internal fun PanesForTests(
    navController: NavHostController,
    startDestination: Any,
    pages: NavGraphBuilder.(Panes) -> Unit,
    frame: @Composable (list: NavBackStackEntry?, content: @Composable (Modifier) -> Unit) -> Unit = { _, content -> content(Modifier) }
) {
    val top by navController.currentBackStackEntryAsState()
    val panes = rememberPanes(navController)
    val isWide = hasTwoPanes()
    val list = remember(top, isWide) { if (isWide) panes.findOpen() else null }
    CompositionLocalProvider(LocalPaneState provides remember(isWide) { PaneState(isWide) }) {
        frame(list) { modifier ->
            val graph = remember(navController) {
                navController.createGraph(startDestination = startDestination) { pages(panes) }
            }
            PanesRow(panes, list, top, modifier) { NavHost(navController = navController, graph = graph) }
        }
    }
}
