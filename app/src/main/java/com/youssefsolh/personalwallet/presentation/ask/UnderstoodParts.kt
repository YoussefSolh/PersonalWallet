package com.youssefsolh.personalwallet.presentation.ask

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.question.AverageStep
import com.youssefsolh.personalwallet.domain.question.CalendarDays
import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.Question
import com.youssefsolh.personalwallet.domain.question.QuestionKind
import com.youssefsolh.personalwallet.domain.question.QuestionPeriod
import com.youssefsolh.personalwallet.domain.question.isAboutEntries
import com.youssefsolh.personalwallet.domain.question.withKind
import com.youssefsolh.personalwallet.domain.question.withPeriod
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.home.DateRangeDialog
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu

@get:StringRes
private val QuestionKind.labelRes: Int
    get() = when (this) {
        QuestionKind.SUM -> R.string.ask_kind_sum
        QuestionKind.COUNT -> R.string.ask_kind_count
        QuestionKind.AVERAGE -> R.string.ask_kind_average
        QuestionKind.BIGGEST -> R.string.ask_kind_biggest
        QuestionKind.BALANCE -> R.string.ask_kind_balance
        QuestionKind.BUDGET_LEFT -> R.string.ask_kind_budget
        QuestionKind.COMPARE -> R.string.ask_kind_compare
    }

@get:StringRes
internal val AverageStep.labelRes: Int
    get() = when (this) {
        AverageStep.DAY -> R.string.ask_per_day
        AverageStep.WEEK -> R.string.ask_per_week
        AverageStep.MONTH -> R.string.ask_per_month
        AverageStep.YEAR -> R.string.ask_per_year
        AverageStep.ENTRY -> R.string.ask_per_entry
    }

/** What was understood, part by part. A tap on one changes it, and the answer follows. */
@Composable
internal fun UnderstoodParts(question: Question, things: AskedThings, onChanged: (Question) -> Unit) {
    val calendar = things.calendar ?: return
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(stringResource(R.string.ask_understood))
        Text(
            text = stringResource(R.string.ask_change_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Part(
                label = stringResource(question.kind.labelRes),
                choices = QuestionKind.entries.map { kind -> stringResource(kind.labelRes) to { onChanged(question.withKind(kind, calendar)) } }
            )
            if (question.kind == QuestionKind.AVERAGE) {
                Part(
                    label = stringResource((question.per ?: AverageStep.MONTH).labelRes),
                    choices = AverageStep.entries.map { step -> stringResource(step.labelRes) to { onChanged(question.copy(per = step)) } }
                )
            }
            if (question.kind.isAboutEntries) TypePart(question, onChanged)
            if (question.kind != QuestionKind.BALANCE) CategoryPart(question, things, onChanged)
            if (question.kind != QuestionKind.BUDGET_LEFT) WalletPart(question, things, onChanged)
            if (question.kind.isAboutEntries) {
                if (question.tag != null) TagPart(question, things, onChanged)
                WordsPart(question, onChanged)
                PeriodPart(question.period, calendar, withAllTime = question.kind != QuestionKind.COMPARE) { onChanged(question.withPeriod(it, calendar)) }
                question.comparedWith?.let { other ->
                    PeriodPart(other, calendar, withAllTime = false, label = stringResource(R.string.ask_compared_with, periodText(other))) {
                        onChanged(question.copy(comparedWith = it))
                    }
                }
            }
        }
    }
}

/** One part of the question. The menu has everything it can be. */
@Composable
private fun Part(label: String, choices: List<Pair<String, () -> Unit>>) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        PartChip(label) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            choices.forEach { (text, choose) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        isOpen = false
                        choose()
                    }
                )
            }
        }
    }
}

@Composable
private fun PartChip(label: String, onClick: () -> Unit) {
    val description = stringResource(R.string.ask_change, label)
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = description },
        trailingIcon = { Icon(painterResource(R.drawable.symbol_arrow_drop_down), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }
    )
}

@Composable
private fun TypePart(question: Question, onChanged: (Question) -> Unit) {
    // A category belongs to one type, so it goes when the other one is chosen
    fun change(type: TransactionType?) = onChanged(if (type == question.type) question else question.copy(type = type, categoryId = null))
    val any = stringResource(R.string.ask_type_any)
    val canBeAny = question.kind == QuestionKind.COUNT || question.kind == QuestionKind.BIGGEST
    Part(
        label = question.type?.let { stringResource(it.labelRes()) } ?: any,
        choices = listOf(TransactionType.EXPENSE, TransactionType.INCOME).map { type -> stringResource(type.labelRes()) to { change(type) } } +
            if (canBeAny) listOf(any to { change(null) }) else emptyList()
    )
}

@Composable
private fun CategoryPart(question: Question, things: AskedThings, onChanged: (Question) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val all = stringResource(if (question.kind == QuestionKind.BUDGET_LEFT) R.string.budget_all_spending else R.string.filter_all_categories)
    PartChip(question.categoryId?.let { id -> categoryDisplayName(id, things.categories.find { it.id == id }?.name) } ?: all) { isOpen = true }
    if (isOpen) {
        val type = question.type ?: TransactionType.EXPENSE.takeIf { question.kind == QuestionKind.BUDGET_LEFT }
        CategoryDialog(
            categories = things.categories.filter { type == null || it.type == type },
            selectedId = question.categoryId,
            onSelected = {
                isOpen = false
                onChanged(question.copy(categoryId = it.id))
            },
            onDismiss = { isOpen = false },
            noneLabel = all,
            onNoneSelected = {
                isOpen = false
                onChanged(question.copy(categoryId = null))
            }
        )
    }
}

/** The wallets with the cards that pay from them. For a balance also the people with whom there are debts. */
@Composable
private fun WalletPart(question: Question, things: AskedThings, onChanged: (Question) -> Unit) {
    val isBalance = question.kind == QuestionKind.BALANCE
    fun change(walletId: String? = null, cardId: String? = null, person: String? = null) =
        onChanged(question.copy(walletId = walletId, debitCardId = cardId, person = person))
    val all = stringResource(R.string.filter_all_wallets)
    val names = things.wallets.map { wallet -> wallet.displayName() to { change(walletId = wallet.id) } }
    val label = question.person
        ?: things.wallets.find { it.id == question.walletId }?.displayName()
        ?: things.cards.find { it.id == question.debitCardId }?.name
        ?: all
    val cards = if (isBalance) emptyList() else things.cards.map { card -> card.name to { change(cardId = card.id) } }
    val people = if (isBalance) things.people.map { person -> person to { change(person = person) } } else emptyList()
    Part(label, listOf(all to { change() }) + names + cards + people)
}

@Composable
private fun TagPart(question: Question, things: AskedThings, onChanged: (Question) -> Unit) = Part(
    label = "#${question.tag}",
    choices = listOf(stringResource(R.string.filter_all_tags) to { onChanged(question.copy(tag = null)) }) +
        things.tags.map { tag -> "#${tag.name}" to { onChanged(question.copy(tag = tag.name)) } }
)

/** Words in the description. Without any, it is the way to look for some. */
@Composable
private fun WordsPart(question: Question, onChanged: (Question) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    PartChip(question.text?.let { stringResource(R.string.ask_words, it) } ?: stringResource(R.string.ask_any_words)) { isOpen = true }
    if (!isOpen) return
    var typed by rememberSaveable { mutableStateOf(question.text.orEmpty()) }
    fun change(words: String) {
        isOpen = false
        onChanged(question.copy(text = words.trim().ifEmpty { null }))
    }
    AlertDialog(
        onDismissRequest = { isOpen = false },
        title = { Text(stringResource(R.string.transaction_description_label)) },
        text = {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it.take(MOST_LETTERS) },
                label = { Text(stringResource(R.string.ask_words_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { change(typed) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = { isOpen = false }) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun PeriodPart(
    period: QuestionPeriod?,
    calendar: CalendarDays,
    withAllTime: Boolean,
    label: String = period?.let { periodText(it) } ?: stringResource(R.string.period_all),
    onChanged: (QuestionPeriod?) -> Unit
) {
    var picksDays by rememberSaveable { mutableStateOf(false) }
    val named = listOf(
        R.string.ask_period_this_week to NamedPeriod.THIS_WEEK,
        R.string.ask_period_last_week to NamedPeriod.LAST_WEEK,
        R.string.period_this_month to NamedPeriod.THIS_MONTH,
        R.string.period_last_month to NamedPeriod.LAST_MONTH,
        R.string.period_this_year to NamedPeriod.THIS_YEAR,
        R.string.ask_period_last_year to NamedPeriod.LAST_YEAR
    ).map { (text, name) -> stringResource(text) to { onChanged(calendar.named(name)) } }
    val all = listOf(stringResource(R.string.period_all) to { onChanged(null) }).filter { withAllTime }
    Part(label, all + named + (stringResource(R.string.reports_period_custom) to { picksDays = true }))
    if (picksDays) {
        DateRangeDialog(
            initialStart = period?.let { LocalDays.start(it.first) },
            initialEnd = period?.let { LocalDays.start(it.last) },
            onConfirm = { start, end ->
                picksDays = false
                val range = PickerDates.range(start, end)
                onChanged(QuestionPeriod(LocalDays.number(range.start), LocalDays.number(range.end)))
            },
            onDismiss = { picksDays = false }
        )
    }
}

private const val MOST_LETTERS = 100
