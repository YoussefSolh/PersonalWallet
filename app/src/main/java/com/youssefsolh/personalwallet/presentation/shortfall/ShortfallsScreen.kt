package com.youssefsolh.personalwallet.presentation.shortfall

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.presentation.left.PlannedIcon
import com.youssefsolh.personalwallet.presentation.left.dayText
import com.youssefsolh.personalwallet.presentation.left.name
import com.youssefsolh.personalwallet.presentation.left.route
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
import com.youssefsolh.personalwallet.presentation.planning.LabelsAndAmount
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

@Composable
fun ShortfallsScreen(onNavigateBack: () -> Unit, onOpen: (route: Any) -> Unit, viewModel: ShortfallsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ShortfallsContent(state, onNavigateBack, onOpen, viewModel::retry)
}

/** The page, drawn from state alone, so that it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortfallsContent(state: ShortfallsUiState, onNavigateBack: () -> Unit, onOpen: (route: Any) -> Unit, onRetry: () -> Unit) = Scaffold(
    topBar = {
        TopAppBar(title = { Text(stringResource(R.string.forecast_weeks)) }, navigationIcon = { BackButton(onNavigateBack) })
    }
) { padding ->
    Box(modifier = Modifier.padding(padding)) {
        val outlook = state.outlook
        val notes = outlook?.let { accountNotes(it) + listOfNotNull(notCountedText(it)) }.orEmpty()
        val explained = listOfNotNull(
            stringResource(R.string.short_explained), if (state.hasCircles) stringResource(R.string.circles_count_too) else null
        ).joinToString(" ")
        when {
            state.loadError != null -> ErrorState(message = state.loadError.asString(), onRetry = onRetry)

            outlook == null -> LoadingState()

            outlook.isUnknown -> UnknownState(onOpen, Modifier.verticalScroll(rememberScrollState()))

            outlook.isAllClear -> EmptyState(
                icon = R.drawable.symbol_task_alt,
                title = stringResource(R.string.short_none),
                message = explained,
                modifier = Modifier.verticalScroll(rememberScrollState())
            )

            outlook.shortfalls.isEmpty() -> EmptyState(
                icon = R.drawable.symbol_account_balance_wallet,
                title = notes.joinToString("\n"),
                message = stringResource(R.string.short_none_else) + "\n\n" + explained,
                modifier = Modifier.verticalScroll(rememberScrollState())
            )

            else -> PageList(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(notes) { Text(text = it, style = MaterialTheme.typography.bodyLarge) }
                items(outlook.shortfalls, key = { it.subject.id }) { ShortfallCard(it, state.today, onOpen) }
                item(key = "explained") { Quiet(explained) }
            }
        }
    }
}

/** After months without the app: what has to be done before it can say anything. */
@Composable
internal fun UnknownState(onOpen: (route: Any) -> Unit, modifier: Modifier = Modifier) = EmptyState(
    icon = R.drawable.symbol_event_repeat,
    title = stringResource(R.string.short_unknown_title),
    message = stringResource(R.string.short_unknown),
    modifier = modifier,
    action = { Button(onClick = { onOpen(RecurringRoute) }) { Text(stringResource(R.string.bills_title)) } }
)

/** The accounts about which "nothing is missing" would not be true. */
@Composable
internal fun accountNotes(outlook: ShortfallOutlook): List<String> = listOfNotNull(
    if (outlook.belowZero.isEmpty()) null else belowZeroText(outlook.belowZero),
    if (outlook.withoutBalance.isEmpty()) null else stringResource(R.string.short_no_balance, formatList(outlook.withoutBalance.map { it.displayName() })),
    if (outlook.notEnough.isEmpty()) null else stringResource(R.string.short_not_enough, formatList(outlook.notEnough.map { it.displayName() }))
)

@Composable
private fun notCountedText(outlook: ShortfallOutlook): String? =
    if (outlook.notCounted.isEmpty()) null else stringResource(R.string.left_not_counted, formatList(outlook.notCounted.map { it.name.asString() }.distinct()))

@Composable
private fun belowZeroText(wallets: List<Wallet>): String = stringResource(R.string.short_below_zero, formatList(wallets.map { it.displayName() }))

/** What is missing, and day by day how it comes to that. */
@Composable
private fun ShortfallCard(shortfall: Shortfall, today: Long, onOpen: (route: Any) -> Unit) = Card(modifier = Modifier.fillMaxWidth()) {
    val unit = shortfall.subject.unit
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(shortfallTitle(shortfall).asString())
        // What is planned that day is in the list below
        shortfallLines(shortfall).dropLast(if (shortfall.causes.isEmpty()) 0 else 1).forEach {
            Text(text = it.asString(), style = MaterialTheme.typography.bodyLarge)
        }
        if (shortfall.isDoubtful) Quiet(stringResource(R.string.short_doubtful))
        if (shortfall.subject is Shortfall.Subject.Everyday) Quiet(stringResource(R.string.short_together, shortfall.subject.currency))
        if (shortfall.notCounted.isNotEmpty()) {
            Quiet(stringResource(R.string.left_not_counted, formatList(shortfall.notCounted.map { "${it.name.asString()} · ${formatMoney(it.amount, it.unit)}" })))
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
    Row(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text = stringResource(R.string.day_today), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(text = formatMoney(shortfall.balance, unit), style = MaterialTheme.typography.titleMedium)
    }
    shortfall.steps.forEachIndexed { index, step ->
        // What is there is known for the end of a day, after everything on it
        StepLine(shortfall, step, isLastOfDay = shortfall.steps.getOrNull(index + 1)?.day != step.day, today, onOpen)
    }
}

@Composable
private fun StepLine(shortfall: Shortfall, step: Shortfall.Step, isLastOfDay: Boolean, today: Long, onOpen: (route: Any) -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button) { onOpen(step.planned.route(today)) }
        .heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    val unit = shortfall.subject.unit
    PlannedIcon(step.planned)
    LabelsAndAmount(
        amount = {
            val change = formatMoney(step.change, unit)
            Text(
                text = if (step.isConverted) stringResource(R.string.forecast_about, change) else change,
                style = MaterialTheme.typography.titleMedium
            )
        }
    ) {
        Text(text = step.planned.name.asString(), style = MaterialTheme.typography.bodyLarge)
        Quiet(dayText(step.day, today))
        if (isLastOfDay) Quiet(stringResource(R.string.wallet_balance_value, formatMoney(step.balance, unit)))
    }
}

@Composable
private fun Quiet(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
