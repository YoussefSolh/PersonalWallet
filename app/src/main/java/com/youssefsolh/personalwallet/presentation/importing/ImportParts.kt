package com.youssefsolh.personalwallet.presentation.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.EntryKind
import com.youssefsolh.personalwallet.domain.importing.FileEntry
import com.youssefsolh.personalwallet.domain.importing.UnreadableRow
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.tags.tagsInList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatSignedMoney
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import com.youssefsolh.personalwallet.ui.theme.moneyColors

@Composable
internal fun ImportCard(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) SectionHeading(title)
            content()
        }
    }
}

/** One of the things to choose from in an [OptionDialog]. */
internal class Option<out T>(
    val value: T,
    val label: String,
    val detail: String? = null,
    val leading: (@Composable () -> Unit)? = null
)

/** Chooses one of several things. A tap on one is the answer. */
@Composable
internal fun <T> OptionDialog(title: String, options: List<Option<T>>, selected: T?, onSelected: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(modifier = Modifier.selectableGroup()) {
                items(options) { option ->
                    RadioRow(
                        label = option.label,
                        detail = option.detail,
                        selected = option.value == selected,
                        onClick = { onSelected(option.value) },
                        leading = option.leading
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
internal fun RadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    leading: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        leading?.invoke()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            if (!detail.isNullOrEmpty()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A transaction as the file tells it. */
@Composable
internal fun EntryRow(entry: FileEntry, currencies: List<Currency>, modifier: Modifier = Modifier) {
    val kind = when (entry.kind) {
        EntryKind.INCOME, EntryKind.EXPENSE -> {
            val categories = if (entry.parts.isEmpty()) listOf(entry.category) else entry.parts.map { it.category }.distinct()
            categories.filterNotNull().map { category -> listOfNotNull(category.parent, category.name).joinToString(" · ") }
                .ifEmpty { null }?.joinToString(stringResource(R.string.list_separator))
        }
        EntryKind.TRANSFER -> entry.toWallet?.name?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.transaction_transfer_to, it) }
            ?: stringResource(R.string.type_transfer)
        EntryKind.BALANCE_UP, EntryKind.BALANCE_DOWN -> stringResource(R.string.category_adjustment)
    }
    val title = entry.description.ifEmpty { kind }
        ?: stringResource(if (entry.kind == EntryKind.INCOME) R.string.type_income else R.string.type_expense)
    val isIn = entry.kind == EntryKind.INCOME || entry.kind == EntryKind.BALANCE_UP
    val unit = currencies.unitOf(entry.wallet.currency)
    val received = entry.receivedAmount?.let { formatMoney(it, currencies.unitOf(entry.toWallet!!.currency)) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOfNotNull(formatDate(entry.time), entry.wallet.name.ifEmpty { null }, kind.takeIf { entry.description.isNotEmpty() }, tagsInList(entry.tags))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val color = when {
            entry.kind == EntryKind.TRANSFER -> MaterialTheme.moneyColors.transfer
            isIn -> MaterialTheme.moneyColors.income
            else -> MaterialTheme.moneyColors.expense
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (entry.kind == EntryKind.TRANSFER) formatMoney(entry.amount, unit) else formatSignedMoney(entry.amount, unit, isIn),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
            // What arrived in another currency
            if (received != null) Text(text = received, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

/** A row that can't be added, with the reason. */
@Composable
internal fun ProblemRow(row: UnreadableRow, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(
            text = stringResource(R.string.import_problem_line, formatCount(row.line), stringResource(row.problem.textRes())),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = row.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
