package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.goals.GoalsRoute
import com.youssefsolh.personalwallet.presentation.navigation.BudgetsRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute

/** The Planning tab until it has a screen of its own: the way to budgets, goals, recurring transactions and debts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanningPlaceholder(onOpen: (route: Any) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_planning)) }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            PlanningLink(
                icon = Icons.Default.Savings,
                title = stringResource(R.string.budgets_title),
                hint = stringResource(R.string.settings_budgets_hint),
                onClick = { onOpen(BudgetsRoute) }
            )
            PlanningLink(
                icon = Icons.Default.Flag,
                title = stringResource(R.string.goals_title),
                hint = null,
                onClick = { onOpen(GoalsRoute) }
            )
            PlanningLink(
                icon = Icons.Default.EventRepeat,
                title = stringResource(R.string.recurring_title),
                hint = stringResource(R.string.settings_recurring_hint),
                onClick = { onOpen(RecurringRoute) }
            )
            PlanningLink(
                icon = Icons.Default.Handshake,
                title = stringResource(R.string.debts_title),
                hint = stringResource(R.string.planning_debts_hint),
                onClick = { onOpen(DebtsRoute) }
            )
        }
    }
}

@Composable
private fun PlanningLink(icon: ImageVector, title: String, hint: String?, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        supportingContent = hint?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) }
    ) { Text(title) }
}
