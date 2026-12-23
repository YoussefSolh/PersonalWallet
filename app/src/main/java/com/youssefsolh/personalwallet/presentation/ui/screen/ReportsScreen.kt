package com.youssefsolh.personalwallet.presentation.ui.screen

import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartGroup
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartScale
import com.youssefsolh.personalwallet.presentation.ui.chart.IncomeExpenseChart
import com.youssefsolh.personalwallet.presentation.ui.chart.LegendDot
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatAxisDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportsViewModel
import com.youssefsolh.personalwallet.ui.theme.chartColors
import java.math.BigDecimal

/** What the reports screen can ask for. */
class ReportsActions(
    val onPeriodSelected: (ReportPeriod) -> Unit = {},
    val onCustomRangeSelected: (startPickerMillis: Long, endPickerMillis: Long?) -> Unit = { _, _ -> },
    val onPreviousPeriod: () -> Unit = {},
    val onNextPeriod: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun ReportsScreen(viewModel: ReportsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // A report is read once, not watched: read it again on every visit, because
    // transactions may have changed while another screen was open
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val actions = remember(viewModel) {
        ReportsActions(
            onPeriodSelected = viewModel::onPeriodSelected,
            onCustomRangeSelected = viewModel::onCustomRangeSelected,
            onPreviousPeriod = viewModel::onPreviousPeriod,
            onNextPeriod = viewModel::onNextPeriod,
            onRetry = viewModel::refresh
        )
    }
    ReportsContent(state = state, actions = actions)
}

/** The reports screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsContent(state: ReportsUiState, actions: ReportsActions) {
    var showRangePicker by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.reports_title)) })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // The period stays in reach whatever is below it: it is the way out of an empty or failed report
            if (state.hasPeriod) {
                PeriodControls(state = state, actions = actions, onPickRange = { showRangePicker = true })
            }

            val report = state.report
            when {
                state.error != null -> ErrorState(message = state.error.asString(), onRetry = actions.onRetry)

                report == null -> LoadingState()

                report.isEmpty -> EmptyState(
                    icon = Icons.Default.BarChart,
                    title = stringResource(R.string.reports_empty_title),
                    message = stringResource(R.string.reports_empty_message)
                )

                else -> ReportBody(report, state.previous)
            }
        }
    }

    if (showRangePicker) {
        DateRangeDialog(
            initialStart = state.startDate.takeIf { state.hasPeriod },
            initialEnd = state.endDate.takeIf { state.hasPeriod },
            onConfirm = { start, end ->
                showRangePicker = false
                actions.onCustomRangeSelected(start, end)
            },
            onDismiss = { showRangePicker = false }
        )
    }
}

@StringRes
private fun ReportPeriod.labelRes(): Int = when (this) {
    ReportPeriod.WEEK -> R.string.reports_period_week
    ReportPeriod.MONTH -> R.string.reports_period_month
    ReportPeriod.YEAR -> R.string.reports_period_year
    ReportPeriod.CUSTOM -> R.string.reports_period_custom
}

/** One row of choices and, under it, the dates they stand for. Everything below shows that period. */
@Composable
private fun PeriodControls(state: ReportsUiState, actions: ReportsActions, onPickRange: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReportPeriod.entries.forEach { period ->
                FilterChip(
                    selected = state.period == period,
                    onClick = {
                        // Week, month and year jump to the current one; a custom range needs its dates first
                        if (period == ReportPeriod.CUSTOM) onPickRange() else actions.onPeriodSelected(period)
                    },
                    label = { Text(stringResource(period.labelRes())) },
                    leadingIcon = if (period == ReportPeriod.CUSTOM) {
                        {
                            Icon(
                                imageVector = Icons.Default.DateRange,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    } else {
                        null
                    }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepButton(
                shown = state.canStep,
                enabled = true,
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                description = stringResource(R.string.cd_reports_previous),
                onClick = actions.onPreviousPeriod
            )
            Text(
                text = formatPeriod(LocalContext.current, state.startDate, state.endDate),
                modifier = Modifier
                    .weight(1f)
                    // Announced when it changes, so stepping through periods can be followed by ear
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center
            )
            StepButton(
                shown = state.canStep,
                enabled = state.canGoForward,
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                description = stringResource(R.string.cd_reports_next),
                onClick = actions.onNextPeriod
            )
        }
    }
}

/** An arrow to the period before or after. When not [shown] it still takes its room, so the dates stay centred. */
@Composable
private fun StepButton(shown: Boolean, enabled: Boolean, icon: ImageVector, description: String, onClick: () -> Unit) {
    if (shown) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(imageVector = icon, contentDescription = description)
        }
    } else {
        Spacer(modifier = Modifier.size(48.dp))
    }
}

@Composable
private fun ReportBody(report: Report, previous: PeriodTotals?) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SummaryCard(report, previous)
        TrendCard(report)
        CategoriesCard(report)
        if (report.hasConvertedAmounts) {
            Text(
                text = stringResource(R.string.reports_converted_note, report.currencyCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The card the parts of a report sit on. The chart colours were chosen for this card colour. */
@Composable
private fun ReportCard(content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** The period in three numbers: what is left, what came in and what went out. */
@Composable
private fun SummaryCard(report: Report, previous: PeriodTotals?) {
    val symbol = report.currencySymbol
    ReportCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Read out as one item: "Net, $1,079.99"
                .semantics(mergeDescendants = true) { }
        ) {
            Text(
                text = stringResource(R.string.reports_net),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatMoney(report.net, symbol),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AmountRow(
            color = MaterialTheme.chartColors.income,
            label = stringResource(R.string.reports_income),
            amount = formatMoney(report.totalIncome, symbol),
            note = previous?.let { changeNote(report.totalIncome, it.income) }
        )
        AmountRow(
            color = MaterialTheme.chartColors.expense,
            label = stringResource(R.string.reports_expenses),
            amount = formatMoney(report.totalExpense, symbol),
            note = previous?.let { changeNote(report.totalExpense, it.expense) }
        )
        if (previous != null) {
            Text(
                text = stringResource(
                    if (previous.isPartial) R.string.reports_compared_partial else R.string.reports_compared
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** "12% more", or nothing when there was nothing before to measure against. */
@Composable
private fun changeNote(current: BigDecimal, before: BigDecimal): String? {
    if (before.signum() <= 0) return null
    val change = (current - before).toDouble() / before.toDouble()
    val percent = formatPercent(kotlin.math.abs(change))
    return when {
        kotlin.math.abs(change) < 0.0005 -> stringResource(R.string.reports_change_same)
        change > 0 -> stringResource(R.string.reports_change_more, percent)
        else -> stringResource(R.string.reports_change_less, percent)
    }
}

/** A name with the dot of its chart colour, and its amount. The amount stays in the text colour. */
@Composable
private fun AmountRow(color: Color, label: String, amount: String, note: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot(color)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            style = MaterialTheme.typography.bodyLarge
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = amount,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End
            )
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@StringRes
private fun ReportGranularity.captionRes(): Int = when (this) {
    ReportGranularity.DAY -> R.string.reports_trend_by_day
    ReportGranularity.WEEK -> R.string.reports_trend_by_week
    ReportGranularity.MONTH -> R.string.reports_trend_by_month
    ReportGranularity.YEAR -> R.string.reports_trend_by_year
}

/** Income and spending over the period, as a chart or, for exact amounts and screen readers, as a table. */
@Composable
private fun TrendCard(report: Report) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val symbol = report.currencySymbol
    var showTable by rememberSaveable { mutableStateOf(false) }
    // The selection belongs to one period; another period starts without one
    var selected by rememberSaveable(report.startDate, report.endDate) { mutableStateOf<Int?>(null) }

    val groups = remember(report, configuration) {
        report.buckets.map { bucket ->
            ChartGroup(
                label = formatAxisDate(context, bucket.start, report.granularity, report.buckets.size),
                income = bucket.income,
                expense = bucket.expense
            )
        }
    }
    // Steps are named without the year unless the period has more than one
    val manyYears = ReportBuckets.unitContaining(report.startDate, ReportGranularity.YEAR).end < report.endDate
    val names = remember(report, configuration) {
        report.buckets.map { formatPeriod(context, it.start, it.end, withYear = manyYears) }
    }

    ReportCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                SectionHeading(stringResource(R.string.reports_trend_title))
                Text(
                    text = stringResource(report.granularity.captionRes(), report.currencyCode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { showTable = !showTable }) {
                Icon(
                    imageVector = if (showTable) Icons.Default.BarChart else Icons.Default.TableRows,
                    contentDescription = stringResource(
                        if (showTable) R.string.cd_reports_show_chart else R.string.cd_reports_show_table
                    )
                )
            }
        }

        if (showTable) {
            TrendTable(report = report, names = names)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendEntry(MaterialTheme.chartColors.income, stringResource(R.string.reports_income))
                LegendEntry(MaterialTheme.chartColors.expense, stringResource(R.string.reports_expenses))
            }
            IncomeExpenseChart(
                groups = groups,
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                description = stringResource(R.string.reports_trend_chart_description)
            )
            val selectedIndex = selected?.takeIf { it in report.buckets.indices }
            Text(
                text = if (selectedIndex == null) {
                    stringResource(R.string.reports_trend_hint)
                } else {
                    stringResource(
                        R.string.reports_trend_readout,
                        names[selectedIndex],
                        formatMoney(report.buckets[selectedIndex].income, symbol),
                        formatMoney(report.buckets[selectedIndex].expense, symbol)
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Two lines from the start, so the card does not grow when a pair is picked
                minLines = 2
            )
        }
    }
}

@Composable
private fun LegendEntry(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LegendDot(color)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The chart's numbers, one step of the period per row. */
@Composable
private fun TrendTable(report: Report, names: List<String>) {
    val symbol = report.currencySymbol
    Column {
        TrendTableRow(
            name = stringResource(R.string.reports_table_period),
            income = stringResource(R.string.reports_income),
            expense = stringResource(R.string.reports_expenses),
            // Each row below says what its amounts are, so the headings are for the eye only
            modifier = Modifier.clearAndSetSemantics { },
            heading = true
        )
        report.buckets.forEachIndexed { index, bucket ->
            val income = formatMoney(bucket.income, symbol)
            val expense = formatMoney(bucket.expense, symbol)
            val rowDescription = stringResource(R.string.reports_trend_readout, names[index], income, expense)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TrendTableRow(
                name = names[index],
                income = income,
                expense = expense,
                modifier = Modifier.clearAndSetSemantics { contentDescription = rowDescription },
                heading = false
            )
        }
    }
}

@Composable
private fun TrendTableRow(name: String, income: String, expense: String, modifier: Modifier, heading: Boolean) {
    val style = if (heading) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall
    val color = if (heading) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = name, modifier = Modifier.weight(1.2f), style = style, color = color)
        Text(text = income, modifier = Modifier.weight(1f), style = style, color = color, textAlign = TextAlign.End)
        Text(text = expense, modifier = Modifier.weight(1f), style = style, color = color, textAlign = TextAlign.End)
    }
}

/** Where the money went: one bar per category, the largest first. */
@Composable
private fun CategoriesCard(report: Report) {
    ReportCard {
        SectionHeading(stringResource(R.string.reports_categories_title))
        if (report.categories.isEmpty()) {
            Text(
                text = stringResource(R.string.reports_categories_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            // Bars are measured against the largest category, which comes first
            val largest = report.categories.first().totalAmount
            report.categories.forEach { spending ->
                CategoryRow(spending = spending, largest = largest, symbol = report.currencySymbol)
            }
        }
    }
}

@Composable
private fun CategoryRow(spending: CategorySpending, largest: BigDecimal, symbol: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Read out as one item: "Food, $420.00, 34.5% of spending, 12 transactions"
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CategoryAvatar(
            icon = spending.category?.icon.orEmpty(),
            colorHex = spending.category?.color,
            size = 40.dp
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = categoryDisplayName(spending.categoryId, spending.category?.name),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatMoney(spending.totalAmount, symbol),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
            }
            // One colour for every category: the length says how much, the row says which
            Box(
                modifier = Modifier
                    .widthIn(min = 4.dp)
                    .fillMaxWidth(ChartScale.fraction(spending.totalAmount, largest))
                    .height(8.dp)
                    .background(
                        color = MaterialTheme.chartColors.expense,
                        shape = RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
                    )
            )
            Text(
                text = pluralStringResource(
                    R.plurals.reports_category_detail,
                    spending.transactionCount,
                    formatPercent(spending.share),
                    spending.transactionCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A calendar to pick the first and the last day of a custom period. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeDialog(
    initialStart: Long?,
    initialEnd: Long?,
    onConfirm: (startPickerMillis: Long, endPickerMillis: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    // The picker counts days in UTC, the report in the device's time zone
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStart?.let { PickerDates.toPickerMillis(it) },
        initialSelectedEndDateMillis = initialEnd?.let { PickerDates.toPickerMillis(it) }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedStartDateMillis?.let { start ->
                        onConfirm(start, pickerState.selectedEndDateMillis)
                    }
                },
                enabled = pickerState.selectedStartDateMillis != null
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    ) {
        // The picker's own header leaves room for a close button, which a dialog does not have
        val dateFormatter = remember { DatePickerDefaults.dateFormatter() }
        DateRangePicker(
            state = pickerState,
            dateFormatter = dateFormatter,
            title = {
                DateRangePickerDefaults.DateRangePickerTitle(
                    displayMode = pickerState.displayMode,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            },
            headline = {
                DateRangePickerDefaults.DateRangePickerHeadline(
                    selectedStartDateMillis = pickerState.selectedStartDateMillis,
                    selectedEndDateMillis = pickerState.selectedEndDateMillis,
                    displayMode = pickerState.displayMode,
                    dateFormatter = dateFormatter,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)
                )
            }
        )
    }
}
