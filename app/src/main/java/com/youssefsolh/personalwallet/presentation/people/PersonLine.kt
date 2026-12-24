package com.youssefsolh.personalwallet.presentation.people

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonWithDebts
import com.youssefsolh.personalwallet.presentation.home.MoneyRow
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonRow
import java.math.BigDecimal
import java.text.BreakIterator

/** One person in the list: what is open with them all in all, and what is due first. */
@Composable
fun PersonLine(row: PersonRow, onClick: () -> Unit) {
    val person = row.person
    val isSettled = person.open.isEmpty()
    // With a single debt there is room to say what it is about
    val only = if (isSettled) person.debts.singleOrNull() else person.open.singleOrNull()
    val amount = when {
        isSettled -> only?.let { formatMoney(it.debt.amount, row.unit) }
        row.total.isUnknown -> null
        else -> formatMoney(row.total.difference.abs(), row.total.unit)
    }
    val direction = when {
        isSettled -> R.string.debt_settled
        row.total.isUnknown -> person.open.map { it.debt.direction }.distinct().singleOrNull()?.labelRes()
        else -> differenceLabel(row.total.difference)
    }?.let { stringResource(it) }
    val details = listOfNotNull(
        dueText(person, row.isOverdue),
        if (only != null) {
            only.debt.description.ifBlank { null }
        } else {
            person.open.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.people_open_debts, it, it) }
        },
        row.total.withoutRate.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.people_without, formatList(it)) }
    )
    val separator = stringResource(R.string.list_separator)
    MoneyRow(
        title = person.name,
        amount = amount.orEmpty(),
        description = (listOfNotNull(person.name, direction, amount) + details).joinToString(separator),
        onClick = onClick,
        subtitle = details.joinToString(" · "),
        subtitleColor = if (row.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        note = direction,
        leading = { PersonAvatar(person.name) }
    )
}

/** When something is due with this person for the first time. Null when nothing has a due date. */
@Composable
private fun dueText(person: PersonWithDebts, isOverdue: Boolean): String? =
    person.open.firstOrNull()?.debt?.dueDate?.let {
        stringResource(if (isOverdue) R.string.debt_overdue else R.string.debt_due_on, formatDate(it))
    }

@StringRes
internal fun DebtDirection.labelRes(): Int = if (this == DebtDirection.LENT) R.string.debt_owes_you else R.string.debt_you_owe

/** Who owes whom, all in all: above zero the person owes the user. */
@StringRes
internal fun differenceLabel(difference: BigDecimal): Int = when (difference.signum()) {
    1 -> R.string.debt_owes_you
    -1 -> R.string.debt_you_owe
    else -> R.string.people_even
}

/** Stands for a person in lists. The name is next to it, so it is not read out. */
@Composable
internal fun PersonAvatar(name: String, size: Dp = 36.dp) {
    // Sized in dp, like the picture of a category: larger text would not fit into it
    val style = TextStyle(fontSize = with(LocalDensity.current) { (size * 0.45f).toSp() }, fontWeight = FontWeight.SemiBold)
    Surface(
        modifier = Modifier.size(size),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = initialOf(name), style = style, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
        }
    }
}

/** What someone would call the first letter of the name: with its accents and vowel signs, or a whole emoji. */
internal fun initialOf(name: String): String {
    val text = name.trimStart()
    if (text.isEmpty()) return ""
    val end = BreakIterator.getCharacterInstance().apply { setText(text) }.next()
    return text.substring(0, end).replaceFirstChar { it.titlecase() }
}
