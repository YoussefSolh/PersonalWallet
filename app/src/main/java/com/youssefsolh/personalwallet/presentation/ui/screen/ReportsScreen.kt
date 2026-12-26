package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ask.rememberAskWording
import com.youssefsolh.personalwallet.presentation.guide.GuideTip
import com.youssefsolh.personalwallet.presentation.guide.GuideTipCard
import com.youssefsolh.personalwallet.presentation.home.DateRangeDialog
import com.youssefsolh.personalwallet.presentation.home.FittingText
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.pdf.PdfRoute
import com.youssefsolh.personalwallet.presentation.pdf.ReportsMenu
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartGroup
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartScale
import com.youssefsolh.personalwallet.presentation.ui.chart.IncomeExpenseChart
import com.youssefsolh.personalwallet.presentation.ui.chart.LegendDot
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageInTwoParts
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.asWideAsTwoParts
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatAxisDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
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
    val onRetry: () -> Unit = {},
    /** Shows or hides the subcategories of a main category. */
    val onCategoryToggled: (categoryId: String) -> Unit = {},
    /** Opens the list of the transactions behind a number. */
    val onOpenTransactions: (TransactionListRoute) -> Unit = {},
    /** To the report on paper, with the period on screen. */
    val onOpenPdf: (PdfRoute) -> Unit = {},
    /** To a question about one's own money. Null in a language in which it can't be asked. */
    val onAsk: (() -> Unit)? = null,
    /** To the look back at a year, by its first moment. */
    val onOpenYear: (Long) -> Unit = {}
)

@Composable
fun ReportsScreen(
    onOpenTransactions: (TransactionListRoute) -> Unit,
    onOpenPdf: (PdfRoute) -> Unit,
    onAsk: () -> Unit,
    onOpenYear: (Long) -> Unit,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // A report is read once, not watched: read it again on every visit, because
    // transactions may have changed while another screen was open
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val currentOnOpenTransactions by rememberUpdatedState(onOpenTransactions)
    val currentOnOpenPdf by rememberUpdatedState(onOpenPdf)
    val currentOnAsk by rememberUpdatedState(onAsk)
    val currentOnOpenYear by rememberUpdatedState(onOpenYear)
    val canAsk = rememberAskWording() != null
    val actions = remember(viewModel, canAsk) {
        ReportsActions(
            onPeriodSelected = viewModel::onPeriodSelected,
            onCustomRangeSelected = viewModel::onCustomRangeSelected,
            onPreviousPeriod = viewModel::onPreviousPeriod,
            onNextPeriod = viewModel::onNextPeriod,
            onRetry = viewModel::refresh,
            onCategoryToggled = viewModel::onCategoryToggled,
            onOpenTransactions = { currentOnOpenTransactions(it) },
            onOpenPdf = { currentOnOpenPdf(it) },
            onAsk = { currentOnAsk() }.takeIf { canAsk },
            onOpenYear = { currentOnOpenYear(it) }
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
            TopAppBar(
                title = { Text(stringResource(R.string.reports_title)) },
                actions = { if (state.hasPeriod) ReportsMenu(onOpenPdf = { actions.onOpenPdf(PdfRoute(state.period, state.startDate, state.endDate)) }) }
            )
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

                report.isEmpty -> Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GuideTipCard(GuideTip.REPORTS, Modifier.inTheMiddle().padding(horizontal = 16.dp, vertical = 8.dp))
                    EmptyState(
                        icon = R.drawable.symbol_bar_chart,
                        title = stringResource(R.string.reports_empty_title),
                        message = stringResource(R.string.reports_empty_message)
                    )
                }

                else -> ReportBody(report, state, actions)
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
internal fun PeriodControls(state: ReportsUiState, actions: ReportsActions, onPickRange: () -> Unit) {
    Column(modifier = Modifier.asWideAsTwoParts()) {
        FlowRow(
            modifier = Modifier
                .selectableGroup()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReportPeriod.entries.forEach { period ->
                ChoiceChip(
                    selected = state.period == period,
                    onClick = {
                        // Week, month and year jump to the current one; a custom range needs its dates first
                        if (period == ReportPeriod.CUSTOM) onPickRange() else actions.onPeriodSelected(period)
                    },
                    label = stringResource(period.labelRes()),
                    icon = R.drawable.symbol_date_range.takeIf { period == ReportPeriod.CUSTOM }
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
                icon = R.drawable.symbol_keyboard_arrow_left,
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
                icon = R.drawable.symbol_keyboard_arrow_right,
                description = stringResource(R.string.cd_reports_next),
                onClick = actions.onNextPeriod
            )
        }
    }
}

/** An arrow to the period before or after. When not [shown] it still takes its room, so the dates stay centred. */
@Composable
private fun StepButton(shown: Boolean, enabled: Boolean, @DrawableRes icon: Int, description: String, onClick: () -> Unit) {
    if (shown) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(painter = painterResource(icon), contentDescription = description)
        }
    } else {
        Spacer(modifier = Modifier.size(48.dp))
    }
}

@Composable
private fun ReportBody(report: Report, state: ReportsUiState, actions: ReportsActions) = PageInTwoParts(
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
    first = {
        GuideTipCard(GuideTip.REPORTS)
        actions.onAsk?.let { onAsk -> WideButton(stringResource(R.string.ask_title), R.drawable.symbol_search, onAsk) }
        state.yearToReview?.let { year ->
            val name = formatPeriod(LocalContext.current, year, ReportBuckets.unitContaining(year, ReportGranularity.YEAR).end)
            WideButton(stringResource(R.string.year_open, name), R.drawable.symbol_calendar_today) { actions.onOpenYear(year) }
        }
        SummaryCard(report, state.previous, actions.onOpenTransactions)
        TrendCard(report)
    },
    second = {
        CategoriesCard(report, TransactionType.EXPENSE, state.openCategories, actions)
        if (report.incomeCategories.isNotEmpty()) CategoriesCard(report, TransactionType.INCOME, state.openCategories, actions)
        if (report.hasConvertedAmounts) {
            Text(
                text = stringResource(R.string.reports_converted_note, report.currencyCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        WithoutRateNote(report.withoutRate)
    }
)

/** The way to another page, as wide as the cards below it. */
@Composable
private fun WideButton(text: String, @DrawableRes icon: Int, onClick: () -> Unit) =
    QuietButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text = text, modifier = Modifier.padding(start = 8.dp).weight(1f))
    }

/** The card the parts of a report sit on. */
@Composable
private fun ReportCard(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** The period in three numbers: what is left, what came in and what went out. */
@Composable
private fun SummaryCard(report: Report, previous: PeriodTotals?, onOpenTransactions: (TransactionListRoute) -> Unit) {
    val unit = report.unit
    fun transactionsOf(type: TransactionType) =
        TransactionListRoute(type = type.name, start = report.startDate, end = report.endDate)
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
            FittingText(
                text = formatMoney(report.net, unit),
                style = MaterialTheme.typography.headlineMedium
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AmountRow(
            color = MaterialTheme.chartColors.income,
            label = stringResource(R.string.reports_income),
            amount = formatMoney(report.totalIncome, unit),
            note = previous?.let { changeNote(it.soFar?.income ?: report.totalIncome, it.income) },
            onClick = { onOpenTransactions(transactionsOf(TransactionType.INCOME)) }
        )
        AmountRow(
            color = MaterialTheme.chartColors.expense,
            label = stringResource(R.string.reports_expenses),
            amount = formatMoney(report.totalExpense, unit),
            note = previous?.let { changeNote(it.soFar?.expense ?: report.totalExpense, it.expense) },
            hollow = true,
            onClick = { onOpenTransactions(transactionsOf(TransactionType.EXPENSE)) }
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

/** A name with the dot of its chart colour, and its amount. The amount stays in the text colour. Opens what it is made of. */
@Composable
private fun AmountRow(color: Color, label: String, amount: String, onClick: () -> Unit, note: String? = null, hollow: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = stringResource(R.string.reports_show_transactions), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot(color, hollow = hollow)
        Spacer(modifier = Modifier.width(8.dp))
        NameAndAmount(
            name = label,
            amount = amount,
            note = note,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painter = painterResource(R.drawable.symbol_keyboard_arrow_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Next to each other, or below each other when the text is large. */
@Composable
private fun NameAndAmount(name: String, amount: String, modifier: Modifier = Modifier, note: String? = null) {
    val isLarge = isTextLarge()
    val content: @Composable (Modifier, Alignment.Horizontal) -> Unit = { nameModifier, amountAlignment ->
        Text(text = name, modifier = nameModifier, style = MaterialTheme.typography.bodyLarge)
        Column(horizontalAlignment = amountAlignment) {
            Text(text = amount, style = MaterialTheme.typography.titleMedium)
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (isLarge) {
        Column(modifier = modifier) { content(Modifier, Alignment.Start) }
    } else {
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            content(Modifier.weight(1f).padding(end = 8.dp), Alignment.End)
        }
    }
}

@StringRes
internal fun ReportGranularity.captionRes(): Int = when (this) {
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
    val unit = report.unit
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
                    painter = painterResource(if (showTable) R.drawable.symbol_bar_chart else R.drawable.symbol_table_rows),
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
                LegendEntry(MaterialTheme.chartColors.expense, stringResource(R.string.reports_expenses), hollow = true)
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
                        formatMoney(report.buckets[selectedIndex].income, unit),
                        formatMoney(report.buckets[selectedIndex].expense, unit)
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
private fun LegendEntry(color: Color, label: String, hollow: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LegendDot(color, hollow = hollow)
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
    val unit = report.unit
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
            val income = formatMoney(bucket.income, unit)
            val expense = formatMoney(bucket.expense, unit)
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
    val isLarge = isTextLarge()
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        // Three columns are too narrow for large text: an amount that is broken in two can be misread
        if (isLarge) Text(text = name, style = style, color = color)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isLarge) Text(text = name, modifier = Modifier.weight(1.2f), style = style, color = color)
            Text(text = income, modifier = Modifier.weight(1f), style = style, color = color, textAlign = TextAlign.End)
            Text(text = expense, modifier = Modifier.weight(1f), style = style, color = color, textAlign = TextAlign.End)
        }
    }
}

/**
 * Where the money went, or where it came from: one bar per main category, the largest first. One with
 * subcategories opens up, any other leads to its transactions.
 */
@Composable
private fun CategoriesCard(report: Report, type: TransactionType, openCategories: Set<String>, actions: ReportsActions) {
    val isIncome = type == TransactionType.INCOME
    val categories = if (isIncome) report.incomeCategories else report.categories
    ReportCard {
        SectionHeading(stringResource(if (isIncome) R.string.reports_income_categories_title else R.string.reports_categories_title))
        if (categories.isEmpty()) {
            Text(
                text = stringResource(R.string.reports_categories_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            // Bars are measured against the largest category, which comes first
            val largest = categories.first().totalAmount
            categories.forEach { spending ->
                CategoryPart(
                    spending = spending,
                    type = type,
                    largest = largest,
                    unit = report.unit,
                    isOpen = spending.categoryId in openCategories,
                    onToggle = { actions.onCategoryToggled(spending.categoryId) },
                    onOpen = { categoryId, withoutSubcategories ->
                        actions.onOpenTransactions(
                            TransactionListRoute(
                                type = type.name,
                                categoryId = categoryId,
                                withoutSubcategories = withoutSubcategories,
                                start = report.startDate,
                                end = report.endDate
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun CategoryPart(
    spending: CategorySpending,
    type: TransactionType,
    largest: BigDecimal,
    unit: MoneyUnit,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onOpen: (categoryId: String, withoutSubcategories: Boolean) -> Unit
) {
    val canOpenUp = spending.parts.isNotEmpty()
    Column {
        CategoryRow(
            spending = spending,
            type = type,
            largest = largest,
            unit = unit,
            isOpen = isOpen.takeIf { canOpenUp },
            onClick = { if (canOpenUp) onToggle() else onOpen(spending.categoryId, false) }
        )
        if (canOpenUp && isOpen) {
            Column(modifier = Modifier.padding(start = 52.dp)) {
                spending.parts.forEach { part ->
                    val isRest = part.categoryId == spending.categoryId
                    SubcategoryRow(
                        name = if (isRest) {
                            stringResource(R.string.reports_category_rest)
                        } else {
                            categoryDisplayName(part.categoryId, part.category?.name)
                        },
                        spending = part,
                        type = type,
                        unit = unit,
                        onClick = { onOpen(part.categoryId, isRest) }
                    )
                }
                TextButton(onClick = { onOpen(spending.categoryId, false) }) {
                    Text(stringResource(R.string.reports_show_transactions))
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    spending: CategorySpending,
    type: TransactionType,
    largest: BigDecimal,
    unit: MoneyUnit,
    /** Null when there are no subcategories to show. */
    isOpen: Boolean?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            // Read out as one item: "Food, $420.00, 34.5% of spending, 12 transactions"
            .clickable(
                onClickLabel = stringResource(R.string.reports_show_transactions).takeIf { isOpen == null },
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                val toggle = {
                    onClick()
                    true
                }
                when (isOpen) {
                    true -> collapse(action = toggle)
                    false -> expand(action = toggle)
                    null -> Unit
                }
            }
            .padding(vertical = 4.dp),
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
            NameAndAmount(
                name = categoryDisplayName(spending.categoryId, spending.category?.name),
                amount = formatMoney(spending.totalAmount, unit)
            )
            // One colour for every category: the length says how much, the row says which
            Box(
                modifier = Modifier
                    .widthIn(min = 4.dp)
                    .fillMaxWidth(ChartScale.fraction(spending.totalAmount, largest))
                    .height(8.dp)
                    .background(
                        color = if (type == TransactionType.INCOME) MaterialTheme.chartColors.income else MaterialTheme.chartColors.expense,
                        shape = RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
                    )
            )
            SpendingDetail(spending, type)
        }
        Icon(
            painter = painterResource(
                when (isOpen) {
                    true -> R.drawable.symbol_keyboard_arrow_up
                    false -> R.drawable.symbol_keyboard_arrow_down
                    null -> R.drawable.symbol_keyboard_arrow_right
                }
            ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A part of a category that is opened up. Leads to its transactions. */
@Composable
private fun SubcategoryRow(name: String, spending: CategorySpending, type: TransactionType, unit: MoneyUnit, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = stringResource(R.string.reports_show_transactions), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.Center
    ) {
        NameAndAmount(name = name, amount = formatMoney(spending.totalAmount, unit))
        SpendingDetail(spending, type)
    }
}

/** "34.5% of spending · 12 transactions", or "of income" */
@Composable
private fun SpendingDetail(spending: CategorySpending, type: TransactionType) {
    Text(
        text = pluralStringResource(
            if (type == TransactionType.INCOME) R.plurals.reports_income_category_detail else R.plurals.reports_category_detail,
            spending.transactionCount,
            formatPercent(spending.share),
            spending.transactionCount
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
