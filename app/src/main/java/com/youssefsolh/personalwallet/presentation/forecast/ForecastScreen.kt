package com.youssefsolh.personalwallet.presentation.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.ForecastMonth
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.presentation.alerts.LinkRow
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.ui.chart.BalanceChart
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartPoint
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatAxisDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

/** What the page can ask for. */
class ForecastActions(
    val onOpenShortfalls: () -> Unit = {},
    val onEstimateCounted: (Boolean) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun ForecastScreen(onNavigateBack: () -> Unit, onOpenShortfalls: () -> Unit, viewModel: ForecastViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ForecastContent(
        state = state,
        actions = ForecastActions(onOpenShortfalls, viewModel::countEstimate, viewModel::retry, viewModel::clearMessage),
        onNavigateBack = onNavigateBack
    )
}

/** The page, drawn from state alone, so that it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForecastContent(state: ForecastUiState, actions: ForecastActions, onNavigateBack: () -> Unit, startsWithTable: Boolean = false) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.forecast_title)) }, navigationIcon = { BackButton(onNavigateBack) })
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            val forecast = state.forecast
            when {
                state.loadError != null -> ErrorState(message = state.loadError.asString(), onRetry = actions.onRetry)

                forecast == null -> LoadingState()

                !forecast.hasWallets -> EmptyState(
                    icon = R.drawable.symbol_account_balance_wallet,
                    title = stringResource(R.string.forecast_title),
                    message = stringResource(R.string.forecast_no_wallets)
                )

                else -> PageList(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "end") { EndCard(forecast) }
                    // The ends of months say nothing about the days between them
                    item(key = "weeks") {
                        LinkRow(stringResource(R.string.forecast_weeks), stringResource(R.string.forecast_weeks_line), onClick = actions.onOpenShortfalls)
                    }
                    item(key = "months") { MonthsCard(forecast, startsWithTable) }
                    item(key = "estimate") { Estimate(forecast, actions.onEstimateCounted) }
                    item(key = "explained") { Explained(forecast, state.hasCircles) }
                }
            }
        }
    }
}

/** What there may be in the end, and when there is the least. */
@Composable
private fun EndCard(forecast: Forecast) {
    val last = forecast.months.last()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(R.string.forecast_end, formatDate(last.end)), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.forecast_about, formatMoney(last.balance, forecast.unit)),
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = stringResource(R.string.forecast_today_balance, formatMoney(forecast.balance, forecast.unit)),
                style = MaterialTheme.typography.bodyMedium
            )
            forecast.lowest?.let { lowest ->
                Text(
                    text = stringResource(R.string.forecast_lowest, formatMoney(lowest.balance, forecast.unit), formatDate(lowest.end)),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** The balances as a line or, for exact amounts and screen readers, as a table. */
@Composable
private fun MonthsCard(forecast: Forecast, startsWithTable: Boolean) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var showTable by rememberSaveable { mutableStateOf(startsWithTable) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val today = stringResource(R.string.forecast_today)
    val points = remember(forecast, configuration, today) {
        listOf(ChartPoint(today, forecast.balance)) + forecast.months.map {
            ChartPoint(formatAxisDate(context, it.end, ReportGranularity.MONTH, forecast.months.size), it.balance)
        }
    }
    PartCard {
        Row(verticalAlignment = Alignment.Top) {
            SectionHeading(stringResource(R.string.forecast_chart_title), Modifier.weight(1f).padding(top = 12.dp))
            IconButton(onClick = { showTable = !showTable }) {
                Icon(
                    painter = painterResource(if (showTable) R.drawable.symbol_show_chart else R.drawable.symbol_table_rows),
                    contentDescription = stringResource(if (showTable) R.string.cd_reports_show_chart else R.string.cd_reports_show_table)
                )
            }
        }
        if (showTable) {
            MonthsTable(forecast.months, forecast.unit)
        } else {
            BalanceChart(
                points = points,
                marked = forecast.lowest?.let { forecast.months.indexOf(it) + 1 },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                description = stringResource(R.string.forecast_chart_description)
            )
            Text(
                text = when (val index = selected?.takeIf { it in points.indices }) {
                    null -> stringResource(R.string.forecast_chart_hint)
                    0 -> stringResource(R.string.forecast_today_balance, formatMoney(forecast.balance, forecast.unit))
                    else -> forecast.months[index - 1].let {
                        stringResource(R.string.forecast_readout, formatDate(it.end), formatMoney(it.balance, forecast.unit))
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2
            )
        }
    }
}

/** One row for each month: what there is at its end, and below it what came in and went out. */
@Composable
private fun MonthsTable(months: List<ForecastMonth>, unit: MoneyUnit) = Column {
    months.forEachIndexed { index, month ->
        val date = formatDate(month.end)
        val balance = formatMoney(month.balance, unit)
        val flows = stringResource(R.string.forecast_flows, formatMoney(month.income, unit), formatMoney(month.spent, unit))
        val spoken = "${stringResource(R.string.forecast_readout, date, balance)}. $flows"
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .clearAndSetSemantics { contentDescription = spoken }
        ) {
            if (isTextLarge()) {
                Text(text = date, style = MaterialTheme.typography.bodyMedium)
                Text(text = balance, style = MaterialTheme.typography.titleSmall)
            } else {
                Row {
                    Text(text = date, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(text = balance, style = MaterialTheme.typography.titleSmall)
                }
            }
            Text(text = flows, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Estimate(forecast: Forecast, onCounted: (Boolean) -> Unit) {
    val estimate = forecast.estimate
    if (estimate == null) {
        Note(stringResource(R.string.forecast_estimate_missing))
    } else {
        SwitchRow(
            title = stringResource(R.string.forecast_estimate_title),
            subtitle = stringResource(
                R.string.forecast_estimate_message,
                formatMoney(estimate.perMonth, forecast.unit), formatDate(estimate.start), formatDate(estimate.end)
            ),
            checked = forecast.isEstimateCounted,
            onCheckedChange = onCounted
        )
    }
}

/** What the numbers are made of, and what is missing in them. */
@Composable
private fun Explained(forecast: Forecast, hasCircles: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeading(stringResource(R.string.forecast_explained_title))
    Note(stringResource(R.string.forecast_uncertain))
    Note(stringResource(R.string.forecast_explained))
    if (hasCircles) Note(stringResource(R.string.circles_count_too))
    if (!forecast.hasIncome) Note(stringResource(R.string.forecast_no_income))
    if (forecast.notCounted.isNotEmpty()) {
        Note(stringResource(R.string.left_not_counted, formatList(forecast.notCounted.map { it.displayName() })))
    }
    WithoutRateNote(forecast.withoutRate)
}

@Composable
private fun Note(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun PartCard(content: @Composable ColumnScope.() -> Unit) = Card(modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
