package com.youssefsolh.personalwallet.presentation.subscriptions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.subscriptions.Subscriptions
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringScreen
import kotlinx.serialization.Serializable

/** What the subscriptions cost. */
@Serializable
data object SubscriptionsRoute

/** The form for a recurring transaction, for a new subscription. */
@Serializable
data object AddSubscriptionRoute

fun NavGraphBuilder.subscriptionScreens(navController: NavHostController) {
    composable<SubscriptionsRoute> { entry ->
        SubscriptionsScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpen = { route -> navController.from(entry) { navigate(route) } }
        )
    }

    composable<AddSubscriptionRoute> { entry ->
        EditRecurringScreen(onNavigateBack = { navController.from(entry) { popBackStack() } }, asSubscription = true)
    }
}

/** The way there from the Planning tab, for whoever has a subscription or something that looks like one. */
@Composable
fun SubscriptionsLine(subscriptions: Subscriptions, onOpen: () -> Unit) {
    if (subscriptions.isEmpty) return
    Card(onClick = opening(SUBSCRIPTIONS, onOpen), modifier = Modifier.fillMaxWidth().asButton()) {
        Column(modifier = Modifier.fillMaxWidth().markedWhileOpen(SUBSCRIPTIONS).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(text = stringResource(R.string.category_expense_subscriptions), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = when {
                    subscriptions.active.isNotEmpty() -> costText(R.string.subs_per_month, subscriptions.perMonth, subscriptions)
                    subscriptions.suggested.isNotEmpty() -> stringResource(R.string.subs_suggested)
                    else -> stringResource(if (subscriptions.paused.isNotEmpty()) R.string.recurring_paused else R.string.subs_ended_title)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The line in the list it is opened from. */
private const val SUBSCRIPTIONS = "subscriptions"
