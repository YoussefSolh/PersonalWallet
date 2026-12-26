package com.youssefsolh.personalwallet.presentation.importing

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.Alphabet
import com.youssefsolh.personalwallet.domain.importing.FileSample
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle

/** Asked for in every file. */
private val USUAL_FIELDS = listOf(ImportField.TYPE, ImportField.CATEGORY, ImportField.WALLET, ImportField.DESCRIPTION, ImportField.CURRENCY)

/** Only shown when the app has found them, so that the others are not in the way. */
private val EXTRA_FIELDS = listOf(
    ImportField.TIME, ImportField.SUBCATEGORY, ImportField.MORE_DESCRIPTION, ImportField.OTHER_WALLET, ImportField.TAGS, ImportField.BALANCE, ImportField.FEE
)

/**
 * Telling the app what is in the columns. What it makes of the first rows stands right below them:
 * when that is right, nobody has to look at the rest.
 */
@Composable
internal fun ColumnsStep(
    state: ColumnsUiState,
    currencies: List<Currency>,
    actions: ImportActions,
    openCurrencies: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reading = state.reading
    val sample = state.sample
    val columns = reading.columns
    val extras = remember { EXTRA_FIELDS.filter { it in columns } }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(columnsIntro(reading.app), style = MaterialTheme.typography.bodyLarge)

        SectionHeading(stringResource(R.string.import_rows_title))
        FileTable(sample)
        LettersButton(state.alphabet, actions.onChooseAlphabet)

        ImportCard(stringResource(R.string.import_result_title)) {
            if (sample.results.isEmpty()) {
                Text(stringResource(R.string.import_result_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            sample.results.forEach { row ->
                row.entry?.let { EntryRow(it, currencies) }
                row.problem?.let { ProblemRow(it) }
            }
        }
        Questions(state, currencies, actions)

        SectionHeading(stringResource(R.string.import_columns_title))
        ColumnPicker(ImportField.DATE, state, actions, isNeeded = true)
        AmountPickers(state, actions)
        (USUAL_FIELDS + extras).forEach { field -> ColumnPicker(field, state, actions) }
        if (ImportField.CURRENCY !in columns) {
            PickerField(
                label = stringResource(R.string.import_currency_title),
                value = currencyName(reading.currency, currencies),
                placeholder = reading.currency,
                onClick = openCurrencies
            )
        }
    }
}

/** "EUR · Euro", in the language of the app also for a currency it does not have yet. */
@Composable
private fun currencyName(code: String, currencies: List<Currency>): String {
    val configuration = LocalConfiguration.current
    val name = remember(configuration, code, currencies) {
        currencies.firstOrNull { it.code == code }?.let { CurrencyCatalog.describe(it) }?.name ?: CurrencyCatalog.find(code)?.name
    }
    return listOfNotNull(code, name).joinToString(" · ")
}

@Composable
private fun columnsIntro(app: SourceApp?): String =
    if (app == null) stringResource(R.string.import_columns_intro) else stringResource(R.string.import_columns_intro_app, app.name())

/** The names of the columns and the first rows below them, as they are in the file. */
@Composable
private fun FileTable(sample: FileSample) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            TableRow(sample.columnNames.indices.map { columnName(sample, it) }, isHeader = true)
            HorizontalDivider()
            sample.rows.forEach { row -> TableRow(row.take(SHOWN_COLUMNS), isHeader = false) }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, isHeader: Boolean) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        cells.take(SHOWN_COLUMNS).forEach { cell ->
            Text(
                text = cell,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isHeader) FontWeight.Bold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(112.dp)
            )
        }
    }
}

/** A table with more columns than this is hard to look through, and the pickers have them all. */
private const val SHOWN_COLUMNS = 30

@Composable
private fun columnName(sample: FileSample, column: Int): String =
    sample.columnNames.getOrNull(column)?.ifEmpty { null } ?: stringResource(R.string.import_column_number, column + 1)

@Composable
private fun LettersButton(selected: Alphabet?, onSelected: (Alphabet) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { isOpen = true }) { Text(stringResource(R.string.import_letters_wrong)) }
    if (isOpen) {
        OptionDialog(
            title = stringResource(R.string.import_letters_title),
            options = Alphabet.entries.map { Option(it, stringResource(it.labelRes())) },
            selected = selected,
            onSelected = {
                isOpen = false
                onSelected(it)
            },
            onDismiss = { isOpen = false }
        )
    }
}

/** For one field: the column it is taken from, with an example of what is in there. */
@Composable
private fun ColumnPicker(field: ImportField, state: ColumnsUiState, actions: ImportActions, isNeeded: Boolean = false) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val sample = state.sample
    val column = state.reading.columns[field]
    val label = stringResource(field.labelRes())
    PickerField(
        label = label,
        value = column?.let { listOf(columnName(sample, it), sample.examples.getOrElse(it) { "" }).filter(String::isNotEmpty).joinToString(" · ") },
        placeholder = stringResource(if (isNeeded) R.string.import_column_choose else R.string.import_column_none),
        onClick = { isOpen = true }
    )
    if (isOpen) {
        val none = listOf(Option<Int?>(null, stringResource(R.string.import_column_none))).takeUnless { isNeeded }.orEmpty()
        OptionDialog(
            title = label,
            options = none + sample.columnNames.indices.map { Option<Int?>(it, columnName(sample, it), sample.examples[it]) },
            selected = column,
            onSelected = {
                isOpen = false
                actions.onChooseColumn(field, it)
            },
            onDismiss = { isOpen = false }
        )
    }
}

@Composable
private fun AmountPickers(state: ColumnsUiState, actions: ImportActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.import_amounts_title), style = MaterialTheme.typography.bodyLarge)
        FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                selected = !state.hasTwoAmounts,
                onClick = { actions.onChooseTwoAmounts(false) },
                label = stringResource(R.string.import_amounts_one)
            )
            ChoiceChip(
                selected = state.hasTwoAmounts,
                onClick = { actions.onChooseTwoAmounts(true) },
                label = stringResource(R.string.import_amounts_two)
            )
        }
    }
    if (state.hasTwoAmounts) {
        ColumnPicker(ImportField.MONEY_IN, state, actions)
        ColumnPicker(ImportField.MONEY_OUT, state, actions)
    } else {
        ColumnPicker(ImportField.AMOUNT, state, actions, isNeeded = true)
    }
}

/** What the file leaves open. Most files leave nothing open. */
@Composable
private fun Questions(state: ColumnsUiState, currencies: List<Currency>, actions: ImportActions) {
    val reading = state.reading
    val sample = state.sample
    sample.dates?.let { dates ->
        Question(stringResource(R.string.import_meaning_title, dates.text)) {
            dates.meanings.forEach { (order, time) ->
                RadioRow(label = formatDate(time), selected = reading.dateOrder == order, onClick = { actions.onChooseDateOrder(order) })
            }
        }
    }
    sample.amounts?.let { amounts ->
        val unit = currencies.unitOf(reading.currency)
        Question(stringResource(R.string.import_meaning_title, amounts.text)) {
            amounts.meanings.forEach { (sign, amount) ->
                RadioRow(label = formatOpenly(amount, unit), selected = reading.decimalSign == sign, onClick = { actions.onChooseDecimalSign(sign) })
            }
        }
    }
    if ("" in sample.unknownTypes) {
        // Nothing in the file says it, so nothing is chosen until the user does
        Question(stringResource(R.string.import_direction_title)) {
            RadioRow(
                label = stringResource(R.string.import_direction_in),
                selected = reading.typeWords[""] == RowKind.INCOME,
                onClick = { actions.onChooseTypeWord("", RowKind.INCOME) }
            )
            RadioRow(
                label = stringResource(R.string.import_direction_out),
                selected = reading.typeWords[""] == RowKind.EXPENSE,
                onClick = { actions.onChooseTypeWord("", RowKind.EXPENSE) }
            )
        }
    } else if (reading.dependsOnMinus && ImportField.AMOUNT in reading.columns) {
        Question(stringResource(R.string.import_direction_title)) {
            RadioRow(
                label = stringResource(R.string.import_direction_in),
                selected = !reading.plainIsExpense,
                onClick = { actions.onChoosePlainIsExpense(false) }
            )
            RadioRow(
                label = stringResource(R.string.import_direction_out),
                selected = reading.plainIsExpense,
                onClick = { actions.onChoosePlainIsExpense(true) }
            )
        }
    }
    sample.unknownTypes.filter { it.isNotEmpty() }.forEach { word -> TypeWordPicker(word, state, actions) }
}

@Composable
private fun Question(text: String, answers: @Composable () -> Unit) {
    ImportCard(text) { Column(modifier = Modifier.selectableGroup()) { answers() } }
}

/** "S" and "H" mean something to the bank. Only the user can say what. */
@Composable
private fun TypeWordPicker(word: String, state: ColumnsUiState, actions: ImportActions) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val meaning = state.reading.typeWords[word]
    val title = stringResource(R.string.import_meaning_title, word)
    PickerField(
        label = title,
        value = meaning?.let { stringResource(it.labelRes()) },
        placeholder = stringResource(R.string.import_meaning_choose),
        onClick = { isOpen = true }
    )
    if (isOpen) {
        OptionDialog(
            title = title,
            options = meaningsOf(word).map { Option(it, stringResource(it.labelRes())) },
            selected = meaning,
            onSelected = {
                isOpen = false
                actions.onChooseTypeWord(word, it)
            },
            onDismiss = { isOpen = false }
        )
    }
}
