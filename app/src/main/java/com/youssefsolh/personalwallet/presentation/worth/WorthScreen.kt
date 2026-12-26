package com.youssefsolh.personalwallet.presentation.worth

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.worth.Worth
import com.youssefsolh.personalwallet.domain.worth.WorthKind
import com.youssefsolh.personalwallet.domain.worth.WorthLine
import com.youssefsolh.personalwallet.domain.worth.WorthOverview
import com.youssefsolh.personalwallet.presentation.planning.LabelsAndAmount
import com.youssefsolh.personalwallet.presentation.ui.chart.BalanceChart
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartPoint
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatAxisDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening

@Composable
fun WorthScreen(
    onNavigateBack: () -> Unit, onAdd: () -> Unit, onOpen: (kind: WorthKind, id: String) -> Unit, viewModel: WorthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WorthContent(state, onNavigateBack, onAdd, onOpen, onRetry = viewModel::retry)
}

/** The page, drawn from state alone, so that it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorthContent(
    state: WorthUiState, onNavigateBack: () -> Unit, onAdd: () -> Unit, onOpen: (kind: WorthKind, id: String) -> Unit, onRetry: () -> Unit,
    startsWithTable: Boolean = false
) {
    Scaffold(
        topBar = { TopAppBar(title = { PageTitle(stringResource(R.string.worth_title)) }, navigationIcon = { BackButton(onNavigateBack) }) },
        floatingActionButton = { if (state.overview != null) AddButton(stringResource(R.string.worth_add), onAdd) }
    ) { padding ->
        val page = Modifier.padding(padding)
        val overview = state.overview
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), page, onRetry)

            overview == null -> LoadingState(page)

            else -> PageList(
                modifier = page,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val worth = overview.worth
                item(key = "total") { TotalCard(worth) }
                if (worth.line.isNotEmpty()) item(key = "line") { LineCard(worth, startsWithTable) }
                if (worth.own.isNotEmpty()) item(key = "own") { Group(stringResource(R.string.worth_own), worth.own, worth.unit, onOpen) }
                if (worth.owe.isNotEmpty()) item(key = "owe") { Group(stringResource(R.string.worth_owe), worth.owe, worth.unit, onOpen) }
                item(key = "explained") { Explained(overview) }
            }
        }
    }
}

@Composable
private fun TotalCard(worth: Worth) = Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )
) {
    Column(modifier = Modifier.padding(20.dp).semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = stringResource(R.string.worth_total), style = MaterialTheme.typography.titleMedium)
        Text(text = stringResource(R.string.forecast_about, formatMoney(worth.total, worth.unit)), style = MaterialTheme.typography.headlineMedium)
        Text(text = stringResource(R.string.worth_own_sum, formatMoney(worth.ownSum, worth.unit)), style = MaterialTheme.typography.bodyMedium)
        if (worth.oweSum.signum() > 0) {
            Text(text = stringResource(R.string.worth_owe_sum, formatMoney(worth.oweSum, worth.unit)), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** How it became so: the ends of the months as a line or, for exact amounts and screen readers, as a table. */
@Composable
private fun LineCard(worth: Worth, startsWithTable: Boolean) = Card(modifier = Modifier.fillMaxWidth()) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var showTable by rememberSaveable { mutableStateOf(startsWithTable) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val today = stringResource(R.string.forecast_today)
    val points = remember(worth, configuration, today) {
        worth.line.mapIndexed { index, point ->
            val label = if (index == worth.line.lastIndex) today else formatAxisDate(context, momentOf(point.day), ReportGranularity.MONTH, worth.line.size)
            ChartPoint(label, point.amount)
        }
    }
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            SectionHeading(stringResource(R.string.worth_line_title), Modifier.weight(1f).padding(top = 12.dp))
            IconButton(onClick = { showTable = !showTable }) {
                Icon(
                    painter = painterResource(if (showTable) R.drawable.symbol_show_chart else R.drawable.symbol_table_rows),
                    contentDescription = stringResource(if (showTable) R.string.cd_reports_show_chart else R.string.cd_reports_show_table)
                )
            }
        }
        if (showTable) {
            Column {
                worth.line.reversed().forEachIndexed { index, point ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) { },
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LabelsAndAmount(amount = { Text(formatMoney(point.amount, worth.unit), style = MaterialTheme.typography.titleSmall) }) {
                            Text(formatDay(point.day), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        } else {
            BalanceChart(
                points = points, marked = null, selectedIndex = selected, onSelectedIndexChange = { selected = it },
                description = stringResource(R.string.worth_line_description), isPast = true
            )
            Text(
                text = selected?.let { worth.line.getOrNull(it) }
                    ?.let { stringResource(R.string.forecast_readout, formatDay(it.day), formatMoney(it.amount, worth.unit)) }
                    ?: stringResource(R.string.forecast_chart_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2
            )
        }
    }
}

@Composable
private fun Group(title: String, lines: List<WorthLine>, unit: MoneyUnit, onOpen: (WorthKind, String) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(title)
        Card(modifier = Modifier.fillMaxWidth()) {
            lines.forEachIndexed { index, line ->
                if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Line(line, unit, onClick = { onOpen(line.holding.kind, line.holding.id) })
            }
        }
    }

@Composable
private fun Line(line: WorthLine, unit: MoneyUnit, onClick: () -> Unit) {
    val holding = line.holding
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .markedWhileOpen(holding.id)
            .clickable(role = Role.Button, onClick = opening(holding.id, onClick))
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(painterResource(holding.kind.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        LabelsAndAmount(
            amount = {
                Text(
                    // The group says already that it is owed
                    text = line.inDefault?.let { formatMoney(it.abs(), unit) } ?: stringResource(R.string.worth_no_rate, holding.currency),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        ) {
            Text(
                text = if (holding.kind == WorthKind.GOAL) GoalLabel.of(holding.name).name else holding.name,
                style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(text = stringResource(holding.kind.label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (holding.isOld && holding.valuedOn != null) {
                Text(
                    text = stringResource(R.string.worth_old_value, formatDay(holding.valuedOn)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary
                )
            }
        }
    }
}

private val WorthKind.icon: Int
    @DrawableRes get() = when (this) {
        WorthKind.WALLET -> R.drawable.symbol_account_balance_wallet
        WorthKind.GOAL -> R.drawable.symbol_savings
        WorthKind.BELONGING -> R.drawable.symbol_diamond
        WorthKind.LENT, WorthKind.BORROWED -> R.drawable.symbol_handshake
        WorthKind.CIRCLE -> R.drawable.symbol_autorenew
        WorthKind.CARD -> R.drawable.symbol_credit_card
        WorthKind.LOAN -> R.drawable.symbol_account_balance
    }

private val WorthKind.label: Int
    get() = when (this) {
        WorthKind.WALLET -> R.string.worth_kind_wallet
        WorthKind.GOAL -> R.string.worth_kind_goal
        WorthKind.BELONGING -> R.string.worth_kind_belonging
        WorthKind.LENT -> R.string.worth_kind_lent
        WorthKind.BORROWED -> R.string.worth_kind_borrowed
        WorthKind.CIRCLE -> R.string.worth_kind_circle
        WorthKind.CARD -> R.string.worth_kind_card
        WorthKind.LOAN -> R.string.worth_kind_loan
    }

/** What the number is made of, and what is missing in it. */
@Composable
private fun Explained(overview: WorthOverview) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    @Composable
    fun Note(text: String) = Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SectionHeading(stringResource(R.string.forecast_explained_title))
    Note(stringResource(R.string.worth_explained))
    if (overview.worth.line.isNotEmpty()) Note(stringResource(R.string.worth_line_explained))
    if (overview.notCounted.isNotEmpty()) Note(stringResource(R.string.left_not_counted, formatList(overview.notCounted.map { it.displayName() })))
    WithoutRateNote(overview.worth.withoutRate)
}
