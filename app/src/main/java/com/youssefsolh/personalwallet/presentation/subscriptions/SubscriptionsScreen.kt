package com.youssefsolh.personalwallet.presentation.subscriptions

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.subscriptions.Subscription
import com.youssefsolh.personalwallet.domain.subscriptions.Subscriptions
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.navigation.AddRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.planning.LabelsAndAmount
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes

/** What the page can ask for. */
class SubscriptionsActions(
    val onOpen: (route: Any) -> Unit = {},
    val onAccept: (Subscription) -> Unit = {},
    val onDecline: (Subscription) -> Unit = {},
    val onEnd: (Subscription) -> Unit = {},
    val onUsePrice: (Subscription) -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun SubscriptionsScreen(onNavigateBack: () -> Unit, onOpen: (route: Any) -> Unit, viewModel: SubscriptionsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SubscriptionsContent(
        state = state,
        actions = SubscriptionsActions(onOpen, viewModel::accept, viewModel::decline, viewModel::end, viewModel::usePrice, viewModel::retry),
        onNavigateBack = onNavigateBack
    )
}

/** The page, drawn from state alone, so that it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsContent(state: SubscriptionsUiState, actions: SubscriptionsActions, onNavigateBack: () -> Unit) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.category_expense_subscriptions)) },
            navigationIcon = { BackButton(onNavigateBack) }
        )
    }
) { padding ->
    Box(modifier = Modifier.padding(padding)) {
        val subscriptions = state.subscriptions
        when {
            state.loadError != null -> ErrorState(message = state.loadError.asString(), onRetry = actions.onRetry)

            subscriptions == null -> LoadingState()

            subscriptions.isEmpty -> EmptyState(
                icon = R.drawable.symbol_event_repeat,
                title = stringResource(R.string.subs_empty_title),
                message = stringResource(R.string.subs_empty_message),
                modifier = Modifier.verticalScroll(rememberScrollState()),
                action = { Button(onClick = { actions.onOpen(AddRecurringRoute) }) { Text(stringResource(R.string.subs_add)) } }
            )

            else -> PageList(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (subscriptions.active.isNotEmpty()) item(key = "cost") { CostCard(subscriptions) }
                items(subscriptions.active, key = { it.rule.id }) { ActiveCard(it, subscriptions, actions) }
                section(R.string.subs_suggested, subscriptions.suggested) { SuggestedCard(it, actions) }
                section(R.string.bills_paused, subscriptions.paused) { SubscriptionCard(it, actions) }
                section(R.string.subs_ended_title, subscriptions.ended) { subscription ->
                    SubscriptionCard(subscription, actions) {
                        Quiet(stringResource(R.string.bill_ended, formatDate(subscription.rule.endDate ?: subscription.rule.nextDate)))
                    }
                }
                if (subscriptions.active.isNotEmpty()) item(key = "explained") { Quiet(stringResource(R.string.subs_explained)) }
            }
        }
    }
}

private fun LazyListScope.section(@StringRes title: Int, all: List<Subscription>, card: @Composable (Subscription) -> Unit) {
    if (all.isEmpty()) return
    item(key = title) { SectionHeading(stringResource(title), modifier = Modifier.padding(top = 8.dp)) }
    items(all, key = { it.rule.id }) { card(it) }
}

/** What all of them cost, in the main currency. */
@Composable
private fun CostCard(subscriptions: Subscriptions) = Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )
) {
    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = costText(R.string.subs_per_year, subscriptions.perYear, subscriptions), style = MaterialTheme.typography.headlineSmall)
        Text(text = costText(R.string.subs_per_month, subscriptions.perMonth, subscriptions), style = MaterialTheme.typography.titleMedium)
        WithoutRateNote(subscriptions.withoutRate, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveCard(subscription: Subscription, subscriptions: Subscriptions, actions: SubscriptionsActions) {
    val name = subscription.name.asString()
    val endLabel = stringResource(R.string.cd_subs_end, name)
    val unit = subscription.unit
    SubscriptionCard(
        subscription, actions,
        buttons = {
            TextButton(
                onClick = { actions.onEnd(subscription) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = endLabel }
            ) { Text(stringResource(R.string.subs_end)) }
            if (subscription.otherPrice != null) {
                FilledTonalButton(onClick = { actions.onUsePrice(subscription) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.subs_use_price))
                }
            }
        }
    ) {
        val inMain = subscription.yearlyInDefault
        val perYear = if (subscription.isConverted && inMain != null) {
            stringResource(R.string.forecast_about, formatMoney(inMain, subscriptions.unit))
        } else {
            formatMoney(subscription.yearly, unit)
        }
        Quiet(stringResource(R.string.subs_per_year, perYear))
        val trial = subscription.trialEndsOn
        if (trial != null) {
            Text(
                text = stringResource(R.string.subs_trial_until, formatDate(LocalDays.start(trial))),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
        Quiet(stringResource(R.string.recurring_next, formatDate(subscription.rule.nextDate)))
        subscription.otherPrice?.let { Quiet(stringResource(R.string.subs_other_price, formatMoney(it.amount, unit))) }
    }
}

@Composable
private fun SuggestedCard(subscription: Subscription, actions: SubscriptionsActions) {
    val name = subscription.name.asString()
    val yes = stringResource(R.string.subs_yes)
    val no = stringResource(R.string.subs_no)
    SubscriptionCard(
        subscription, actions,
        buttons = {
            TextButton(onClick = { actions.onDecline(subscription) }, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$no: $name" }) {
                Text(no)
            }
            FilledTonalButton(onClick = { actions.onAccept(subscription) }, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$yes: $name" }) {
                Text(yes)
            }
        }
    )
}

/** One of them. A tap opens its form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubscriptionCard(
    subscription: Subscription,
    actions: SubscriptionsActions,
    buttons: (@Composable () -> Unit)? = null,
    details: @Composable ColumnScope.() -> Unit = {}
) = Card(onClick = { actions.onOpen(EditRecurringRoute(subscription.rule.id)) }, modifier = Modifier.fillMaxWidth().asButton()) {
    val rule = subscription.rule
    Row(
        modifier = Modifier.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CategoryAvatar(icon = subscription.category?.icon ?: "💰", colorHex = subscription.category?.color, size = 40.dp)
        LabelsAndAmount(
            amount = {
                Text(
                    text = formatMoney(rule.amount, subscription.unit),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        ) {
            Text(text = subscription.name.asString(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Quiet(stringResource(rule.frequency.labelRes()))
            details()
            val before = rule.previousAmount
            val since = rule.amountChangedOn
            if (before != null && since != null) {
                Quiet(
                    stringResource(
                        R.string.subs_price_changed,
                        formatMoney(before, subscription.unit), formatMoney(rule.amount, subscription.unit), formatDate(LocalDays.start(since))
                    )
                )
            }
        }
    }
    if (buttons != null) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) { buttons() }
    }
}

private val Subscription.unit: MoneyUnit get() = wallet?.unit ?: MoneyUnit.ofCode(currency)

@Composable
private fun Quiet(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
